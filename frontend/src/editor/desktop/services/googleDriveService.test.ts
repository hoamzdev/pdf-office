import { beforeEach, afterEach, describe, expect, it, vi } from "vitest";

const mocks = vi.hoisted(() => ({
  invoke: vi.fn(),
  fetch: vi.fn(),
  download: vi.fn(),
  list: vi.fn(),
  upload: vi.fn(),
}));
vi.mock("@tauri-apps/api/core", () => ({ invoke: mocks.invoke }));
vi.mock("@editor/services/googleDriveTransport", () => ({
  googleDriveFetch: mocks.fetch,
}));
vi.mock("@editor-core/services/googleDriveService", () => ({
  GOOGLE_DRIVE_FOLDER_MIME: "application/vnd.google-apps.folder",
  downloadGoogleDriveFile: mocks.download,
  listGoogleDriveFiles: mocks.list,
  uploadGoogleDriveFile: mocks.upload,
}));

let drive: typeof import("@editor/services/googleDriveService");
beforeEach(async () => {
  vi.resetModules();
  localStorage.clear();
  for (const mock of Object.values(mocks)) mock.mockReset();
  vi.stubEnv(
    "VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_ID",
    "desktop.apps.googleusercontent.com",
  );
  vi.stubEnv("VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_SECRET", "desktop-secret");
  mocks.invoke.mockResolvedValue({
    accessToken: "native-token",
    expiresIn: 3600,
    pickedFileIds: ["one", "two"],
  });
  drive = await import("@editor/services/googleDriveService");
});
afterEach(() => {
  vi.unstubAllEnvs();
});

describe("desktop Google Drive", () => {
  it("prepares without loading web SDKs and requires the desktop client", async () => {
    await expect(drive.prepareGoogleDrive()).resolves.toBeUndefined();
    expect(drive.googleDriveNeedsBrowserPreparation).toBe(false);
    expect(mocks.invoke).not.toHaveBeenCalled();
    vi.stubEnv("VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_ID", " ");
    expect(drive.googleDriveConfigured()).toBe(false);
    await expect(drive.prepareGoogleDrive()).rejects.toThrow("desktop");
    vi.stubEnv(
      "VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_ID",
      "desktop.apps.googleusercontent.com",
    );
    vi.stubEnv("VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_SECRET", " ");
    expect(drive.googleDriveConfigured()).toBe(false);
  });

  it("reuses the native session for saves", async () => {
    expect(await drive.authorizeGoogleDrive()).toBe("native-token");
    expect(await drive.authorizeGoogleDrive()).toBe("native-token");
    expect(mocks.invoke).toHaveBeenCalledTimes(1);
    expect(mocks.invoke).toHaveBeenCalledWith("google_drive_authorize", {
      clientId: "desktop.apps.googleusercontent.com",
      clientSecret: "desktop-secret",
      pickFiles: false,
      foldersOnly: false,
    });
  });

  it("opens sign-in and the picker in a single native flow", async () => {
    const result = await drive.selectGoogleDriveFiles();
    expect(mocks.invoke).toHaveBeenCalledTimes(1);
    expect(mocks.invoke.mock.calls[0][1]).toMatchObject({
      pickFiles: true,
      foldersOnly: false,
    });
    expect(result.accessToken).toBe("native-token");
    expect(result.docs.map((doc) => doc.id)).toEqual(["one", "two"]);
    expect(await drive.authorizeGoogleDrive()).toBe("native-token");
    expect(mocks.invoke).toHaveBeenCalledTimes(1);
  });

  it("uses the token returned by the folder selection", async () => {
    await drive.authorizeGoogleDrive();
    mocks.invoke.mockResolvedValueOnce({
      accessToken: "folder-token",
      expiresIn: 3600,
      pickedFileIds: ["folder"],
    });
    const selection = await drive.selectGoogleDriveFiles(true);
    expect(selection.accessToken).toBe("folder-token");
    expect(selection.docs[0]).toMatchObject({
      id: "folder",
      mimeType: "application/vnd.google-apps.folder",
    });
    expect(await drive.authorizeGoogleDrive()).toBe("folder-token");
    expect(mocks.invoke.mock.calls[1][1]).toMatchObject({
      pickFiles: true,
      foldersOnly: true,
    });
  });

  it("reconnects after a 401/expired transfer error", async () => {
    await drive.authorizeGoogleDrive();
    mocks.upload.mockRejectedValueOnce(new Error("Phiên đã hết hạn (401)"));
    await expect(
      drive.uploadGoogleDriveFile(new File(["pdf"], "a.pdf"), "native-token"),
    ).rejects.toThrow("hết hạn");
    await drive.authorizeGoogleDrive();
    expect(mocks.invoke).toHaveBeenCalledTimes(2);
  });

  it("revokes the Google session independently of HVH login", async () => {
    await drive.authorizeGoogleDrive();
    mocks.fetch.mockResolvedValueOnce({ ok: true });
    await drive.disconnectGoogleDrive();
    expect(mocks.fetch).toHaveBeenCalledWith(
      "https://oauth2.googleapis.com/revoke",
      expect.objectContaining({ method: "POST", body: "token=native-token" }),
    );
    await drive.authorizeGoogleDrive();
    expect(mocks.invoke).toHaveBeenCalledTimes(2);
  });
});
