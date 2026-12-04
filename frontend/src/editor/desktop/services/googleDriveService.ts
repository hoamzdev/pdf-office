import { invoke } from "@tauri-apps/api/core";
import { googleDriveFetch } from "@editor/services/googleDriveTransport";
import {
  downloadGoogleDriveFile as downloadFile,
  listGoogleDriveFiles as listFiles,
  uploadGoogleDriveFile as uploadFile,
  GOOGLE_DRIVE_FOLDER_MIME,
  type GoogleDriveItem,
  type GoogleDriveListResult,
} from "@editor-core/services/googleDriveService";

export { GOOGLE_DRIVE_FOLDER_MIME };
export type { GoogleDriveItem, GoogleDriveListResult };

interface NativeDriveResult {
  accessToken: string;
  expiresIn: number;
  refreshToken?: string;
  pickedFileIds: string[];
}

interface StoredDriveSession {
  accessToken: string;
  expiresAt: number;
  refreshToken?: string;
}

const SESSION_STORAGE_KEY = "hvh.googleDriveSessions.v2";
type AccessMode = "read" | "file";

const sessions: Partial<Record<AccessMode, StoredDriveSession>> = {};
let sessionLoaded = false;

export const googleDriveNeedsBrowserPreparation = false;

function readSession(
  mode: AccessMode = "read",
): StoredDriveSession | undefined {
  if (!sessionLoaded) {
    sessionLoaded = true;
    try {
      // Old sessions requested both scopes. Require a fresh, single-scope grant.
      localStorage.removeItem("hvh.googleDriveSession");
      const raw = localStorage.getItem(SESSION_STORAGE_KEY);
      if (raw) {
        const stored = JSON.parse(raw) as Partial<
          Record<AccessMode, Partial<StoredDriveSession>>
        >;
        for (const accessMode of ["read", "file"] as const) {
          const parsed = stored?.[accessMode];
          if (
            parsed &&
            typeof parsed.accessToken === "string" &&
            typeof parsed.expiresAt === "number"
          ) {
            sessions[accessMode] = {
              accessToken: parsed.accessToken,
              expiresAt: parsed.expiresAt,
              refreshToken:
                typeof parsed.refreshToken === "string"
                  ? parsed.refreshToken
                  : undefined,
            };
          }
        }
      }
    } catch {
      // Storage unavailable; stay in memory.
    }
  }
  return sessions[mode];
}

function writeSession(
  next: StoredDriveSession | undefined,
  mode: AccessMode = "read",
): void {
  sessions[mode] = next;
  sessionLoaded = true;
  try {
    if (sessions.read || sessions.file) {
      localStorage.setItem(SESSION_STORAGE_KEY, JSON.stringify(sessions));
    } else {
      localStorage.removeItem(SESSION_STORAGE_KEY);
    }
  } catch {
    // Ignore storage write errors.
  }
}

export function googleDriveConfigured(): boolean {
  return Boolean(
    import.meta.env.VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_ID?.trim() &&
    import.meta.env.VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_SECRET?.trim(),
  );
}

export function googleDriveSupported(): boolean {
  return true;
}

export function isGoogleDriveConnected(): boolean {
  const current = readSession();
  return Boolean(
    current && (current.expiresAt > Date.now() || current.refreshToken),
  );
}

export async function prepareGoogleDrive(): Promise<void> {
  if (!googleDriveConfigured())
    throw new Error(
      "Google Drive cho desktop chưa được cấu hình. Liên hệ quản trị viên để bật tính năng này.",
    );
}

async function authenticate(
  pickFiles: boolean,
  foldersOnly = false,
  writeAccess = false,
): Promise<NativeDriveResult> {
  await prepareGoogleDrive();
  const result = await invoke<NativeDriveResult>("google_drive_authorize", {
    clientId: import.meta.env.VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_ID.trim(),
    clientSecret:
      import.meta.env.VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_SECRET?.trim(),
    pickFiles,
    foldersOnly,
    writeAccess,
  });
  const mode: AccessMode = pickFiles || writeAccess ? "file" : "read";
  readSession(mode);
  writeSession(
    {
      accessToken: result.accessToken,
      expiresAt: Date.now() + (result.expiresIn - 60) * 1000,
      refreshToken: result.refreshToken,
    },
    mode,
  );
  return result;
}

async function refreshSession(
  refreshToken: string,
  mode: AccessMode,
): Promise<string> {
  await prepareGoogleDrive();
  const result = await invoke<NativeDriveResult>("google_drive_refresh", {
    clientId: import.meta.env.VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_ID.trim(),
    clientSecret:
      import.meta.env.VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_SECRET?.trim(),
    refreshToken,
  });
  writeSession(
    {
      accessToken: result.accessToken,
      expiresAt: Date.now() + (result.expiresIn - 60) * 1000,
      refreshToken: result.refreshToken || refreshToken,
    },
    mode,
  );
  return result.accessToken;
}

async function authorizeSession(mode: AccessMode): Promise<string> {
  const current = readSession(mode);
  if (current && current.expiresAt > Date.now()) return current.accessToken;
  if (current?.refreshToken) {
    try {
      return await refreshSession(current.refreshToken, mode);
    } catch {
      writeSession(undefined, mode);
    }
  }
  return (await authenticate(false, false, mode === "file")).accessToken;
}

export async function authorizeGoogleDrive(): Promise<string> {
  return authorizeSession("read");
}

/** Legacy system-browser picker (only used if a caller explicitly requests native picker). */
export async function selectGoogleDriveFiles(foldersOnly = false): Promise<{
  accessToken: string;
  docs: google.picker.DocumentObject[];
}> {
  const result = await authenticate(true, foldersOnly);
  return {
    accessToken: result.accessToken,
    docs: result.pickedFileIds.map((id) => ({
      id,
      mimeType: foldersOnly ? GOOGLE_DRIVE_FOLDER_MIME : "",
    })),
  };
}

export async function disconnectGoogleDrive(): Promise<void> {
  const previous = [readSession(), readSession("file")];
  writeSession(undefined);
  writeSession(undefined, "file");
  const tokens = new Set(
    previous.flatMap((session) =>
      session ? [session.refreshToken || session.accessToken] : [],
    ),
  );
  const results = await Promise.allSettled(
    Array.from(tokens, (token) =>
      googleDriveFetch("https://oauth2.googleapis.com/revoke", {
        method: "POST",
        headers: { "Content-Type": "application/x-www-form-urlencoded" },
        body: new URLSearchParams({ token }).toString(),
      }),
    ),
  );
  if (
    results.some(
      (result) =>
        result.status === "rejected" ||
        (!result.value.ok && result.value.status !== 400),
    )
  )
    throw new Error("Không thu hồi được quyền Google Drive. Hãy thử lại.");
}

async function withSession<T>(
  action: () => Promise<T>,
  mode: AccessMode = "read",
): Promise<T> {
  try {
    return await action();
  } catch (error) {
    const message = error instanceof Error ? error.message : String(error);
    if (message.includes("hết hạn") || message.includes("401")) {
      const current = readSession(mode);
      if (current?.refreshToken) {
        writeSession(
          {
            ...current,
            expiresAt: 0,
          },
          mode,
        );
      } else {
        writeSession(undefined, mode);
      }
    }
    throw error;
  }
}

export function listGoogleDriveFiles(
  accessToken: string,
  options?: {
    folderId?: string;
    search?: string;
    pageToken?: string;
    foldersOnly?: boolean;
  },
): Promise<GoogleDriveListResult> {
  return withSession(() => listFiles(accessToken, options));
}

export function downloadGoogleDriveFile(
  doc: google.picker.DocumentObject,
  accessToken: string,
): Promise<File> {
  const mode =
    readSession("file")?.accessToken === accessToken ? "file" : "read";
  return withSession(() => downloadFile(doc, accessToken), mode);
}

export async function uploadGoogleDriveFile(
  file: File,
  _accessToken: string,
  folderId?: string,
): Promise<void> {
  const accessToken = await authorizeSession("file");
  return withSession(() => uploadFile(file, accessToken, folderId), "file");
}
