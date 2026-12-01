import {
  describe,
  it,
  expect,
  vi,
  beforeEach,
  afterEach,
  type Mock,
} from "vitest";
import { renderHook, waitFor, act } from "@testing-library/react";
import { TestQueryProvider } from "@editor/tests/utils/TestQueryProvider";
import {
  useEndpointEnabled,
  useMultipleEndpointsEnabled,
} from "@editor/hooks/useEndpointConfig";
import apiClient from "@editor/services/apiClient";

const t = (_k: string, fallback?: string) => fallback;
const translation = { t };
vi.mock("react-i18next", () => ({
  useTranslation: () => translation,
  initReactI18next: { type: "3rdParty", init: () => {} },
}));
vi.mock("@editor/i18n", () => ({
  default: { t: (_k: string, fallback?: string) => fallback ?? _k },
}));

vi.mock("@editor/services/apiClient", () => ({
  default: { get: vi.fn() },
}));
const mockGet = apiClient.get as unknown as Mock;

let mode: "saas" | "selfhosted" | "local" = "selfhosted";
let localProcessingOnly = false;
vi.mock("@editor/services/connectionModeService", () => ({
  connectionModeService: {
    getCachedLocalProcessingOnly: () => localProcessingOnly,
    subscribeToModeChanges: () => () => {},
    getCurrentMode: () => Promise.resolve(mode),
    getCurrentConfig: () =>
      Promise.resolve({
        mode,
        server_config: null,
        lock_connection_mode: false,
        local_processing_only: localProcessingOnly,
      }),
  },
}));

let backendStatus: "stopped" | "starting" | "healthy" | "unhealthy" = "healthy";
let backendUrl: string | null = "http://127.0.0.1:8080";
const backendListeners = new Set<(s: string) => void>();
vi.mock("@editor/services/tauriBackendService", () => ({
  tauriBackendService: {
    get isOnline() {
      return backendStatus === "healthy";
    },
    getBackendUrl: () => backendUrl,
    subscribeToStatus: (listener: (s: string) => void) => {
      backendListeners.add(listener);
      return () => backendListeners.delete(listener);
    },
  },
}));
function setBackendStatus(next: typeof backendStatus) {
  backendStatus = next;
  act(() => backendListeners.forEach((l) => l(next)));
}

let selfHostedStatus: "idle" | "checking" | "online" | "offline" = "online";
const selfHostedListeners = new Set<(s: { status: string }) => void>();
vi.mock("@editor/services/selfHostedServerMonitor", () => ({
  selfHostedServerMonitor: {
    getSnapshot: () => ({
      status: selfHostedStatus,
      isOnline: selfHostedStatus === "online",
      serverUrl: null,
    }),
    subscribe: (listener: (s: { status: string }) => void) => {
      selfHostedListeners.add(listener);
      listener({ status: selfHostedStatus });
      return () => selfHostedListeners.delete(listener);
    },
  },
}));

const NONE: string[] = [];

beforeEach(() => {
  vi.clearAllMocks();
  localProcessingOnly = false;
  mode = "selfhosted";
  backendStatus = "healthy";
  backendUrl = "http://127.0.0.1:8080";
  selfHostedStatus = "online";
  backendListeners.clear();
  selfHostedListeners.clear();
});

afterEach(() => {
  vi.useRealTimers();
});

describe("desktop endpoint availability with static pdf_tools catalog", () => {
  it("resolves enabled and disabled endpoints without hitting removed availability APIs", async () => {
    mode = "selfhosted";
    const { result } = renderHook(
      () => useMultipleEndpointsEnabled(["merge-pdfs", "ocr-pdf", "pdf-to-pdfa"]),
      { wrapper: TestQueryProvider },
    );

    await waitFor(() => expect(result.current.loading).toBe(false));
    expect(result.current.endpointStatus).toEqual({
      "merge-pdfs": true,
      "ocr-pdf": false,
      "pdf-to-pdfa": false,
    });
    expect(mockGet).not.toHaveBeenCalled();
  });

  it("holds loading while the backend is not online, without fetching", async () => {
    backendStatus = "starting";
    selfHostedStatus = "online";

    const { result } = renderHook(
      () => useMultipleEndpointsEnabled(["merge-pdfs"]),
      {
        wrapper: TestQueryProvider,
      },
    );

    await new Promise((r) => setTimeout(r, 20));
    expect(result.current.loading).toBe(true);
    expect(mockGet).not.toHaveBeenCalled();
  });

  it("resolves once the backend reports healthy", async () => {
    backendStatus = "starting";

    const { result } = renderHook(
      () => useMultipleEndpointsEnabled(["merge-pdfs"]),
      {
        wrapper: TestQueryProvider,
      },
    );
    await new Promise((r) => setTimeout(r, 20));
    expect(result.current.loading).toBe(true);

    setBackendStatus("healthy");

    await waitFor(() => expect(result.current.loading).toBe(false));
    expect(result.current.endpointStatus["merge-pdfs"]).toBe(true);
  });

  it("reports nothing loading when asked for no endpoints", async () => {
    const { result } = renderHook(() => useMultipleEndpointsEnabled(NONE), {
      wrapper: TestQueryProvider,
    });
    await waitFor(() => expect(result.current.loading).toBe(false));
    expect(result.current.endpointStatus).toEqual({});
    expect(mockGet).not.toHaveBeenCalled();
  });

  it("useEndpointEnabled starts optimistically and resolves static status", async () => {
    const { result } = renderHook(() => useEndpointEnabled("ocr-pdf"), {
      wrapper: TestQueryProvider,
    });
    expect(result.current.enabled).toBe(true);
    await waitFor(() => expect(result.current.enabled).toBe(false));
  });
});
