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

const SESSION_STORAGE_KEY = "hvh.googleDriveSession";

let session: StoredDriveSession | undefined;
let sessionLoaded = false;

export const googleDriveNeedsBrowserPreparation = false;

function readSession(): StoredDriveSession | undefined {
  if (!sessionLoaded) {
    sessionLoaded = true;
    try {
      const raw = localStorage.getItem(SESSION_STORAGE_KEY);
      if (raw) {
        const parsed = JSON.parse(raw) as Partial<StoredDriveSession>;
        if (
          typeof parsed.accessToken === "string" &&
          typeof parsed.expiresAt === "number"
        ) {
          session = {
            accessToken: parsed.accessToken,
            expiresAt: parsed.expiresAt,
            refreshToken:
              typeof parsed.refreshToken === "string"
                ? parsed.refreshToken
                : undefined,
          };
        }
      }
    } catch {
      // Storage unavailable; stay in memory.
    }
  }
  return session;
}

function writeSession(next: StoredDriveSession | undefined): void {
  session = next;
  sessionLoaded = true;
  try {
    if (next) {
      localStorage.setItem(SESSION_STORAGE_KEY, JSON.stringify(next));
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
): Promise<NativeDriveResult> {
  await prepareGoogleDrive();
  const result = await invoke<NativeDriveResult>("google_drive_authorize", {
    clientId: import.meta.env.VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_ID.trim(),
    clientSecret:
      import.meta.env.VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_SECRET?.trim(),
    pickFiles,
    foldersOnly,
  });
  const previousRefresh = readSession()?.refreshToken;
  writeSession({
    accessToken: result.accessToken,
    expiresAt: Date.now() + (result.expiresIn - 60) * 1000,
    refreshToken: result.refreshToken || previousRefresh,
  });
  return result;
}

async function refreshSession(refreshToken: string): Promise<string> {
  await prepareGoogleDrive();
  const result = await invoke<NativeDriveResult>("google_drive_refresh", {
    clientId: import.meta.env.VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_ID.trim(),
    clientSecret:
      import.meta.env.VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_SECRET?.trim(),
    refreshToken,
  });
  writeSession({
    accessToken: result.accessToken,
    expiresAt: Date.now() + (result.expiresIn - 60) * 1000,
    refreshToken: result.refreshToken || refreshToken,
  });
  return result.accessToken;
}

export async function authorizeGoogleDrive(): Promise<string> {
  const current = readSession();
  if (current && current.expiresAt > Date.now()) return current.accessToken;
  if (current?.refreshToken) {
    try {
      return await refreshSession(current.refreshToken);
    } catch {
      writeSession(undefined);
    }
  }
  return (await authenticate(false)).accessToken;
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
  const previous = readSession();
  writeSession(undefined);
  if (!previous) return;
  const tokenToRevoke = previous.refreshToken || previous.accessToken;
  const response = await googleDriveFetch(
    "https://oauth2.googleapis.com/revoke",
    {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: new URLSearchParams({ token: tokenToRevoke }).toString(),
    },
  );
  if (!response.ok && response.status !== 400)
    throw new Error("Không thu hồi được quyền Google Drive. Hãy thử lại.");
}

async function withSession<T>(action: () => Promise<T>): Promise<T> {
  try {
    return await action();
  } catch (error) {
    const message = error instanceof Error ? error.message : String(error);
    if (message.includes("hết hạn") || message.includes("401")) {
      const current = readSession();
      if (current?.refreshToken) {
        writeSession({
          ...current,
          expiresAt: 0,
        });
      } else {
        writeSession(undefined);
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
  return withSession(() => downloadFile(doc, accessToken));
}

export function uploadGoogleDriveFile(
  file: File,
  accessToken: string,
  folderId?: string,
): Promise<void> {
  return withSession(() => uploadFile(file, accessToken, folderId));
}
