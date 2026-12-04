/** Shared state for filling existing PDF fields in the viewer. */
import React, {
  createContext,
  useCallback,
  useContext,
  useMemo,
  useReducer,
  useRef,
  useState,
  useSyncExternalStore,
} from "react";
import { useDebouncedCallback } from "@mantine/hooks";
import { isAxiosError } from "axios";
import type {
  FormField,
  FormFillState,
  WidgetCoordinates,
} from "@editor/tools/formFill/types";
import type { IFormDataProvider } from "@editor/tools/formFill/providers/types";
import { PdfiumFormProvider } from "@editor/tools/formFill/providers/PdfiumFormProvider";

type Listener = () => void;

/**
 * External store that holds form values outside of React state.
 *
 * This avoids triggering full context re-renders on every keystroke.
 * Components subscribe per-field via useSyncExternalStore, so only
 * the widget being edited re-renders.
 */
class FormValuesStore {
  private _fieldListeners = new Map<string, Set<Listener>>();
  private _globalListeners = new Set<Listener>();

  private _values: Record<string, string> = {};

  get values(): Record<string, string> {
    return this._values;
  }

  private _version = 0;

  get version(): number {
    return this._version;
  }

  getValue(fieldName: string): string {
    return this._values[fieldName] ?? "";
  }

  setValue(fieldName: string, value: string): void {
    if (this._values[fieldName] === value) return;
    this._values = { ...this._values, [fieldName]: value };
    this._version++;
    this._fieldListeners.get(fieldName)?.forEach((l) => l());
    this._globalListeners.forEach((l) => l());
  }

  /** Replace all values (e.g., on fetch or reset) */
  reset(values: Record<string, string> = {}): void {
    this._values = values;
    this._version++;
    for (const listeners of this._fieldListeners.values()) {
      listeners.forEach((l) => l());
    }
    this._globalListeners.forEach((l) => l());
  }

  /** Subscribe to a single field's value changes */
  subscribeField(fieldName: string, listener: Listener): () => void {
    if (!this._fieldListeners.has(fieldName)) {
      this._fieldListeners.set(fieldName, new Set());
    }
    this._fieldListeners.get(fieldName)!.add(listener);
    return () => {
      this._fieldListeners.get(fieldName)?.delete(listener);
    };
  }

  /** Subscribe to any value change */
  subscribeGlobal(listener: Listener): () => void {
    this._globalListeners.add(listener);
    return () => {
      this._globalListeners.delete(listener);
    };
  }
}

type Action =
  | { type: "FETCH_START" }
  | { type: "FETCH_SUCCESS"; fields: FormField[] }
  | { type: "FETCH_ERROR"; error: string }
  | { type: "MARK_DIRTY" }
  | { type: "SET_ACTIVE_FIELD"; fieldName: string | null }
  | { type: "SET_VALIDATION_ERRORS"; errors: Record<string, string> }
  | { type: "CLEAR_VALIDATION_ERROR"; fieldName: string }
  | { type: "MARK_CLEAN" }
  | { type: "RESET" };

const initialState: FormFillState = {
  fields: [],
  values: {}, // kept for backward compat but canonical values live in FormValuesStore
  loading: false,
  error: null,
  activeFieldName: null,
  isDirty: false,
  validationErrors: {},
};

function reducer(state: FormFillState, action: Action): FormFillState {
  switch (action.type) {
    case "FETCH_START":
      return { ...state, loading: true, error: null };
    case "FETCH_SUCCESS": {
      return {
        ...state,
        fields: action.fields,
        values: {}, // values managed by FormValuesStore
        loading: false,
        error: null,
        isDirty: false,
      };
    }
    case "FETCH_ERROR":
      return { ...state, loading: false, error: action.error };
    case "MARK_DIRTY":
      if (state.isDirty) return state; // avoid unnecessary re-render
      return { ...state, isDirty: true };
    case "SET_ACTIVE_FIELD":
      return { ...state, activeFieldName: action.fieldName };
    case "SET_VALIDATION_ERRORS": {
      // The debounce mints a fresh identical map ~3x/s while typing; without this every
      // keystroke re-renders every consumer and every mounted page overlay.
      const prev = state.validationErrors;
      const next = action.errors;
      const keys = Object.keys(next);
      if (
        keys.length === Object.keys(prev).length &&
        keys.every((k) => prev[k] === next[k])
      ) {
        return state;
      }
      return { ...state, validationErrors: next };
    }
    case "CLEAR_VALIDATION_ERROR": {
      if (!state.validationErrors[action.fieldName]) return state;
      const { [action.fieldName]: _, ...rest } = state.validationErrors;
      return { ...state, validationErrors: rest };
    }
    case "MARK_CLEAN":
      return { ...state, isDirty: false };
    case "RESET":
      return initialState;
    default:
      return state;
  }
}

export interface FormFillContextValue {
  state: FormFillState;
  fetchFields: (file: File | Blob, fileId?: string) => Promise<void>;
  setValue: (fieldName: string, value: string) => void;
  setActiveField: (fieldName: string | null) => void;
  submitForm: (file: File | Blob, flatten?: boolean) => Promise<Blob>;
  getField: (fieldName: string) => FormField | undefined;
  getFieldsForPage: (pageIndex: number) => FormField[];
  getValue: (fieldName: string) => string;
  validateForm: () => boolean;
  reset: () => void;
  fieldsByPage: Map<number, FormField[]>;
  forFileId: string | null;
}

const FormFillContext = createContext<FormFillContextValue | null>(null);

/**
 * Separate context for the values store.
 * This allows useFieldValue() to subscribe without depending on the main context.
 */
const FormValuesStoreContext = createContext<FormValuesStore | null>(null);

export const useFormFill = (): FormFillContextValue => {
  const ctx = useContext(FormFillContext);
  if (!ctx) {
    throw new Error("useFormFill must be used within a FormFillProvider");
  }
  return ctx;
};

/**
 * Subscribe to a single field's value. Only re-renders when that specific
 * field's value changes — not when any other form value changes.
 *
 * Uses useSyncExternalStore for tear-free reads.
 */
export function useFieldValue(fieldName: string): string {
  const store = useContext(FormValuesStoreContext);
  if (!store) {
    throw new Error("useFieldValue must be used within a FormFillProvider");
  }

  const subscribe = useCallback(
    (cb: () => void) => store.subscribeField(fieldName, cb),
    [store, fieldName],
  );
  const getSnapshot = useCallback(
    () => store.getValue(fieldName),
    [store, fieldName],
  );

  return useSyncExternalStore(subscribe, getSnapshot);
}

/**
 * Subscribe to all values (e.g., for progress counters or form submission).
 * Re-renders on every value change — use sparingly.
 */
export function useAllFormValues(): Record<string, string> {
  const store = useContext(FormValuesStoreContext);
  if (!store) {
    throw new Error("useAllFormValues must be used within a FormFillProvider");
  }

  const subscribe = useCallback(
    (cb: () => void) => store.subscribeGlobal(cb),
    [store],
  );
  const getSnapshot = useCallback(() => store.values, [store]);

  return useSyncExternalStore(subscribe, getSnapshot);
}

const pdfiumProvider = new PdfiumFormProvider();
export function FormFillProvider({
  children,
  provider: providerProp,
}: {
  children: React.ReactNode;
  provider?: IFormDataProvider;
}) {
  const providerRef = useRef(providerProp ?? pdfiumProvider);
  providerRef.current = providerProp ?? pdfiumProvider;
  const [state, dispatch] = useReducer(reducer, initialState);
  const fieldsRef = useRef<FormField[]>([]);
  fieldsRef.current = state.fields;
  const fetchVersionRef = useRef(0);
  const forFileIdRef = useRef<string | null>(null);
  const [forFileId, setForFileId] = useState<string | null>(null);
  const lastKnownFileIdRef = useRef<string | null>(null);
  const [valuesStore] = useState(() => new FormValuesStore());
  const fetchFields = useCallback(
    async (file: File | Blob, fileId?: string) => {
      // Increment version so any in-flight fetch for a previous file is discarded.
      const version = ++fetchVersionRef.current;

      // Same document reloading means the typed values are still the user's; a different one
      // means they belong to a document that is no longer open.
      const sameDocument = (fileId ?? null) === lastKnownFileIdRef.current;
      const carried = sameDocument ? { ...valuesStore.values } : {};

      lastKnownFileIdRef.current = fileId ?? null;
      // Immediately clear previous state so FormFieldOverlay's stale-file guards
      // prevent rendering fields from a previous document during the fetch.
      forFileIdRef.current = null;
      setForFileId(null);
      valuesStore.reset({});
      dispatch({ type: "RESET" });
      dispatch({ type: "FETCH_START" });
      try {
        const fields = await providerRef.current.fetchFields(file);
        // If another fetch or reset happened while we were waiting, discard this result
        if (fetchVersionRef.current !== version) {
          console.debug(
            "[FormFill] Discarding stale fetch result (version mismatch)",
          );
          return;
        }

        // Initialise values in the external store
        const values: Record<string, string> = {};
        let edited = false;
        for (const field of fields) {
          const stored = field.value ?? "";
          values[field.name] = carried[field.name] ?? stored;
          edited = edited || values[field.name] !== stored;
        }
        valuesStore.reset(values);
        forFileIdRef.current = fileId ?? null;
        setForFileId(fileId ?? null);
        dispatch({ type: "FETCH_SUCCESS", fields });
        // After FETCH_SUCCESS, which clears the flag; and only when a value genuinely differs,
        // or the unsaved-changes prompt cries wolf on every navigation.
        if (edited) {
          dispatch({ type: "MARK_DIRTY" });
        }
      } catch (err) {
        if (fetchVersionRef.current !== version) return; // stale
        const msg =
          (isAxiosError<{ message?: string }>(err)
            ? err.response?.data?.message
            : undefined) ||
          (err instanceof Error ? err.message : undefined) ||
          "Failed to fetch form fields";
        dispatch({ type: "FETCH_ERROR", error: msg });
      }
    },
    [valuesStore],
  );

  const validateFieldDebounced = useDebouncedCallback((fieldName: string) => {
    const field = fieldsRef.current.find((f) => f.name === fieldName);
    if (!field || !field.required) return;

    const val = valuesStore.getValue(fieldName);
    if (!val || val.trim() === "" || val === "Off") {
      dispatch({
        type: "SET_VALIDATION_ERRORS",
        errors: {
          ...state.validationErrors,
          [fieldName]: `${field.label} is required`,
        },
      });
    } else {
      dispatch({ type: "CLEAR_VALIDATION_ERROR", fieldName });
    }
  }, 300);

  const validateForm = useCallback((): boolean => {
    const errors: Record<string, string> = {};
    for (const field of fieldsRef.current) {
      const val = valuesStore.getValue(field.name);
      if (field.required && (!val || val.trim() === "" || val === "Off")) {
        errors[field.name] = `${field.label} is required`;
      }
    }
    dispatch({ type: "SET_VALIDATION_ERRORS", errors });
    return Object.keys(errors).length === 0;
  }, [valuesStore]);

  const setValue = useCallback(
    (fieldName: string, value: string) => {
      // Update external store (triggers per-field subscribers only)
      valuesStore.setValue(fieldName, value);
      // Mark form as dirty in React state (only triggers re-render once)
      dispatch({ type: "MARK_DIRTY" });
      validateFieldDebounced(fieldName);
    },
    [valuesStore, validateFieldDebounced],
  );

  const setActiveField = useCallback((fieldName: string | null) => {
    dispatch({ type: "SET_ACTIVE_FIELD", fieldName });
  }, []);

  const submitForm = useCallback(
    async (file: File | Blob, flatten = false) => {
      const blob = await providerRef.current.fillForm(
        file,
        valuesStore.values,
        flatten,
      );
      return blob;
    },
    [valuesStore],
  );

  const getField = useCallback(
    (fieldName: string) => fieldsRef.current.find((f) => f.name === fieldName),
    [],
  );

  const getFieldsForPage = useCallback(
    (pageIndex: number) =>
      fieldsRef.current.filter((f) =>
        f.widgets?.some((w: WidgetCoordinates) => w.pageIndex === pageIndex),
      ),
    [],
  );

  const getValue = useCallback(
    (fieldName: string) => valuesStore.getValue(fieldName),
    [valuesStore],
  );

  const reset = useCallback(() => {
    // Increment version to invalidate any in-flight fetch
    fetchVersionRef.current++;
    forFileIdRef.current = null;
    setForFileId(null);
    valuesStore.reset({});
    dispatch({ type: "RESET" });
  }, [valuesStore]);

  const fieldsByPage = useMemo(() => {
    const map = new Map<number, FormField[]>();
    for (const field of state.fields) {
      const pageIdx = field.widgets?.[0]?.pageIndex ?? 0;
      if (!map.has(pageIdx)) map.set(pageIdx, []);
      map.get(pageIdx)!.push(field);
    }
    return map;
  }, [state.fields]);

  const value = useMemo<FormFillContextValue>(
    () => ({
      state,
      fetchFields,
      setValue,
      setActiveField,
      submitForm,
      getField,
      getFieldsForPage,
      getValue,
      validateForm,
      reset,
      fieldsByPage,
      forFileId,
    }),
    [
      state,
      fetchFields,
      setValue,
      setActiveField,
      submitForm,
      getField,
      getFieldsForPage,
      getValue,
      validateForm,
      reset,
      fieldsByPage,
      forFileId,
    ],
  );
  return (
    <FormValuesStoreContext.Provider value={valuesStore}>
      <FormFillContext.Provider value={value}>
        {children}
      </FormFillContext.Provider>
    </FormValuesStoreContext.Provider>
  );
}
export default FormFillContext;
