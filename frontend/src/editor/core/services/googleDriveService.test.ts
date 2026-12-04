import { beforeEach, afterEach, describe, expect, it, vi } from "vitest";

vi.mock("i18next", () => ({
  default: {
    t: (_key: string, fallback: string) => fallback,
    resolvedLanguage: "vi-VN",
  },
}));

let service: typeof import("@editor/services/googleDriveService");
const fetchMock = vi.fn();
const doc = {
  id: "file-123",
  name: "Report.pdf",
  mimeType: "application/pdf",
  resourceKey: "key-123",
} as google.picker.DocumentObject;
const metadata = (mimeType = "application/pdf", name = "Report.pdf") =>
  new Response(
    JSON.stringify({ name, mimeType, capabilities: { canDownload: true } }),
  );

beforeEach(async () => {
  vi.resetModules();
  vi.stubEnv("VITE_GOOGLE_DRIVE_CLIENT_ID", "client-id");
  vi.stubEnv("VITE_GOOGLE_DRIVE_API_KEY", "api-key");
  vi.stubEnv("VITE_GOOGLE_DRIVE_APP_ID", "123456");
  vi.stubGlobal("fetch", fetchMock.mockReset());
  service = await import("@editor/services/googleDriveService");
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.unstubAllEnvs();
  vi.restoreAllMocks();
});

describe("Google Drive file transfers", () => {
  it("only requires the web client ID for the in-app Drive browser", () => {
    expect(service.googleDriveConfigured()).toBe(true);
    vi.stubEnv("VITE_GOOGLE_DRIVE_APP_ID", " ");
    vi.stubEnv("VITE_GOOGLE_DRIVE_API_KEY", " ");
    expect(service.googleDriveConfigured()).toBe(true);
    vi.stubEnv("VITE_GOOGLE_DRIVE_CLIENT_ID", " ");
    expect(service.googleDriveConfigured()).toBe(false);
  });

  it("does not enable the web picker inside Tauri", () => {
    vi.stubGlobal("__TAURI_INTERNALS__", {});
    expect(service.googleDriveSupported()).toBe(false);
  });

  it("downloads binary files with authorization and resource keys", async () => {
    fetchMock.mockResolvedValueOnce(metadata()).mockResolvedValueOnce({
      ok: true,
      blob: async () => new Blob(["pdf-data"]),
    });
    const file = await service.downloadGoogleDriveFile(doc, "access-token");
    expect(file.name).toBe("Report.pdf");
    expect(file.type).toBe("application/pdf");
    expect(file.size).toBe(8);
    expect(fetchMock.mock.calls[1][0]).toContain(
      "alt=media&supportsAllDrives=true",
    );
    const init = fetchMock.mock.calls[1][1];
    expect(init.headers.get("Authorization")).toBe("Bearer access-token");
    expect(init.headers.get("X-Goog-Drive-Resource-Keys")).toBe(
      "file-123/key-123",
    );
    expect(init.credentials).toBe("omit");
  });

  it.each(["document", "spreadsheet", "presentation", "drawing"])(
    "exports Google %s documents as PDF",
    async (kind) => {
      fetchMock
        .mockResolvedValueOnce(
          metadata(`application/vnd.google-apps.${kind}`, "Budget"),
        )
        .mockResolvedValueOnce(new Response("pdf"));
      const file = await service.downloadGoogleDriveFile(doc, "token");
      expect(file.name).toBe("Budget.pdf");
      expect(file.type).toBe("application/pdf");
      expect(fetchMock.mock.calls[1][0]).toContain(
        "/export?mimeType=application%2Fpdf",
      );
    },
  );

  it("respects the owner's download restriction", async () => {
    fetchMock.mockResolvedValueOnce(
      new Response(
        JSON.stringify({
          mimeType: "application/pdf",
          capabilities: { canDownload: false },
        }),
      ),
    );
    await expect(service.downloadGoogleDriveFile(doc, "token")).rejects.toThrow(
      "không cho phép",
    );
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("rejects unsupported Workspace files without attempting a media download", async () => {
    fetchMock.mockResolvedValueOnce(
      metadata("application/vnd.google-apps.form"),
    );
    await expect(service.downloadGoogleDriveFile(doc, "token")).rejects.toThrow(
      "chưa hỗ trợ",
    );
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("reports expired authorization", async () => {
    fetchMock.mockResolvedValueOnce(new Response("", { status: 401 }));
    await expect(service.downloadGoogleDriveFile(doc, "token")).rejects.toThrow(
      "hết hạn",
    );
  });

  it("creates a named copy in the chosen folder and transfers the current file bytes", async () => {
    const file = new File(["edited-pdf"], "Edited.pdf", {
      type: "application/pdf",
    });
    const location =
      "https://www.googleapis.com/upload/drive/v3/files?upload_id=123";
    fetchMock
      .mockResolvedValueOnce(
        new Response("", { headers: { Location: location } }),
      )
      .mockResolvedValueOnce(new Response("{}"));
    await service.uploadGoogleDriveFile(file, "token", "folder-id");
    const init = fetchMock.mock.calls[0][1];
    expect(init.method).toBe("POST");
    expect(JSON.parse(init.body)).toEqual({
      name: "Edited.pdf",
      mimeType: "application/pdf",
      parents: ["folder-id"],
    });
    expect(fetchMock.mock.calls[1][0]).toBe(location);
    expect(fetchMock.mock.calls[1][1].body).toBe(file);
    expect(fetchMock.mock.calls[1][1].method).toBe("PUT");
  });

  it("does not forward tokens to an unexpected upload host", async () => {
    fetchMock.mockResolvedValueOnce(
      new Response("", { headers: { Location: "https://example.com/upload" } }),
    );
    await expect(
      service.uploadGoogleDriveFile(new File(["pdf"], "a.pdf"), "token"),
    ).rejects.toThrow("phiên tải lên");
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("surfaces upload permission failures", async () => {
    fetchMock.mockResolvedValueOnce(new Response("", { status: 403 }));
    await expect(
      service.uploadGoogleDriveFile(new File(["pdf"], "a.pdf"), "token"),
    ).rejects.toThrow("quyền truy cập");
  });
});

describe("Google authorization", () => {
  it("reuses an in-memory token and clears it on disconnect", async () => {
    const revoke = vi.fn();
    const requestAccessToken = vi.fn();
    const initTokenClient = vi.fn((config) => {
      requestAccessToken.mockImplementation(() =>
        config.callback({
          access_token: "token",
          expires_in: "3600",
          scope:
            "https://www.googleapis.com/auth/drive.readonly https://www.googleapis.com/auth/drive.file",
        }),
      );
      return { requestAccessToken };
    });
    const hasGrantedAllScopes = vi.fn(
      (response: { scope: string }, ...scopes: string[]) =>
        scopes.every((scope) => response.scope.split(" ").includes(scope)),
    );
    vi.stubGlobal("google", {
      accounts: {
        oauth2: { initTokenClient, hasGrantedAllScopes, revoke },
      },
    });
    expect(await service.authorizeGoogleDrive()).toBe("token");
    expect(await service.authorizeGoogleDrive()).toBe("token");
    expect(initTokenClient).toHaveBeenCalledTimes(1);
    expect(initTokenClient.mock.calls[0][0].scope).toBe(
      "https://www.googleapis.com/auth/drive.readonly https://www.googleapis.com/auth/drive.file",
    );
    expect(hasGrantedAllScopes).toHaveBeenCalledWith(
      expect.any(Object),
      "https://www.googleapis.com/auth/drive.readonly",
      "https://www.googleapis.com/auth/drive.file",
    );
    service.disconnectGoogleDrive();
    expect(revoke).toHaveBeenCalledWith("token", expect.any(Function));
    await service.authorizeGoogleDrive();
    expect(initTokenClient).toHaveBeenCalledTimes(2);
  });

  it("rejects consent denial", async () => {
    vi.stubGlobal("google", {
      accounts: {
        oauth2: {
          initTokenClient: (config: {
            callback: (response: unknown) => void;
          }) => ({
            requestAccessToken: () =>
              config.callback({ error: "access_denied" }),
          }),
        },
      },
    });
    await expect(service.authorizeGoogleDrive()).rejects.toThrow(
      "Chưa được cấp đủ quyền",
    );
  });

  it("rejects partial consent without saving a connected session", async () => {
    vi.stubGlobal("google", {
      accounts: {
        oauth2: {
          initTokenClient: (config: {
            callback: (response: unknown) => void;
          }) => ({
            requestAccessToken: () =>
              config.callback({
                access_token: "partial-token",
                expires_in: "3600",
                scope: "https://www.googleapis.com/auth/drive.file",
              }),
          }),
          hasGrantedAllScopes: (
            response: { scope: string },
            ...scopes: string[]
          ) =>
            scopes.every((scope) => response.scope.split(" ").includes(scope)),
        },
      },
    });
    await expect(service.authorizeGoogleDrive()).rejects.toThrow(
      "Chưa được cấp đủ quyền",
    );
    expect(service.isGoogleDriveConnected()).toBe(false);
  });
});

describe("Drive browsing failures", () => {
  it("loads a page of files with the granted access token", async () => {
    fetchMock.mockResolvedValueOnce(
      new Response(
        JSON.stringify({
          files: [
            { id: "one", name: "Report.pdf", mimeType: "application/pdf" },
          ],
          nextPageToken: "next",
        }),
      ),
    );
    const result = await service.listGoogleDriveFiles("granted-token");
    expect(result.files[0].name).toBe("Report.pdf");
    expect(result.nextPageToken).toBe("next");
    const [url, init] = fetchMock.mock.calls[0];
    expect(new URL(url).searchParams.get("q")).toBe(
      "trashed = false and 'root' in parents",
    );
    expect(init.headers.get("Authorization")).toBe("Bearer granted-token");
  });

  it.each(["accessNotConfigured", "SERVICE_DISABLED"])(
    "explains that the API must be enabled for %s",
    async (reason) => {
      fetchMock.mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            error: { errors: [{ reason }], details: [{ reason }] },
          }),
          { status: 403 },
        ),
      );
      await expect(service.listGoogleDriveFiles("token")).rejects.toThrow(
        "Google Drive API chưa được bật",
      );
    },
  );

  it("explains insufficient scope instead of reporting an empty Drive", async () => {
    fetchMock.mockResolvedValueOnce(
      new Response(
        JSON.stringify({
          error: { errors: [{ reason: "insufficientPermissions" }] },
        }),
        { status: 403 },
      ),
    );
    await expect(service.listGoogleDriveFiles("token")).rejects.toThrow(
      "Thiếu quyền đọc Google Drive",
    );
  });

  it("handles non-JSON error responses", async () => {
    fetchMock.mockResolvedValueOnce(
      new Response("Unavailable", { status: 503 }),
    );
    await expect(service.listGoogleDriveFiles("token")).rejects.toThrow(
      "HTTP 503",
    );
  });
});
