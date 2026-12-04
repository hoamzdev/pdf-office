import { act, renderHook } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import type { ReactNode } from "react";
import {
  FormFillProvider,
  useFieldValue,
  useFormFill,
} from "@editor/tools/formFill/FormFillContext";
import type { IFormDataProvider } from "@editor/tools/formFill/providers/types";
import type { FormField } from "@editor/tools/formFill/types";

vi.mock("@editor/tools/formFill/providers/PdfiumFormProvider", () => ({
  PdfiumFormProvider: class {},
}));

const field: FormField = {
  name: "name",
  label: "Name",
  type: "text",
  value: "Original",
  options: null,
  displayOptions: null,
  required: false,
  readOnly: false,
  multiSelect: false,
  multiline: false,
  tooltip: null,
  widgets: [{ pageIndex: 0, x: 10, y: 10, width: 100, height: 20 }],
};

function setup() {
  const provider: IFormDataProvider = {
    name: "test",
    fetchFields: vi.fn().mockResolvedValue([field]),
    fillForm: vi
      .fn()
      .mockResolvedValue(new Blob(["filled"], { type: "application/pdf" })),
  };
  const hook = renderHook(
    () => ({ form: useFormFill(), value: useFieldValue("name") }),
    {
      wrapper: ({ children }: { children: ReactNode }) => (
        <FormFillProvider provider={provider}>{children}</FormFillProvider>
      ),
    },
  );
  return { ...hook, provider };
}

describe("existing PDF forms in the viewer", () => {
  it("keeps typed values on reload and exports them through the local provider", async () => {
    const { result, provider } = setup();
    const file = new File(["pdf"], "form.pdf");
    await act(() => result.current.form.fetchFields(file, "one"));
    act(() => result.current.form.setValue("name", "Edited"));
    expect(result.current.value).toBe("Edited");
    await act(() => result.current.form.fetchFields(file, "one"));
    expect(result.current.value).toBe("Edited");
    expect(result.current.form.state.isDirty).toBe(true);
    await act(() => result.current.form.submitForm(file));
    expect(provider.fillForm).toHaveBeenCalledWith(
      file,
      { name: "Edited" },
      false,
    );
    await act(() => result.current.form.fetchFields(file, "two"));
    expect(result.current.value).toBe("Original");
    expect(result.current.form.state.isDirty).toBe(false);
  });

  it("ignores an older extraction that finishes after the user switches PDFs", async () => {
    const { result, provider } = setup();
    let completeOld!: (fields: FormField[]) => void;
    vi.mocked(provider.fetchFields).mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          completeOld = resolve;
        }),
    );
    const file = new File(["pdf"], "form.pdf");
    let old!: Promise<void>;
    act(() => {
      old = result.current.form.fetchFields(file, "old");
    });
    await act(() => result.current.form.fetchFields(file, "new"));
    await act(async () => {
      completeOld([{ ...field, value: "Stale" }]);
      await old;
    });
    expect(result.current.form.forFileId).toBe("new");
    expect(result.current.value).toBe("Original");
  });
});
