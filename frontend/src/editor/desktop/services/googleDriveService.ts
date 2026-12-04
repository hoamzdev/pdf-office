import { invoke } from "@tauri-apps/api/core";
import { googleDriveFetch } from "@editor/services/googleDriveTransport";
import {
  downloadGoogleDriveFile as downloadFile,
  uploadGoogleDriveFile as uploadFile,
} from "@editor-core/services/googleDriveService";

interface NativeDriveResult {
  accessToken: string;
  expiresIn: number;
  pickedFileIds: string[];
}

let session: { accessToken: string; expiresAt: number } | undefined;
export const googleDriveNeedsBrowserPreparation = false;

export function googleDriveConfigured(): boolean {
  return Boolean(
    import.meta.env.VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_ID?.trim() &&
    import.meta.env.VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_SECRET?.trim(),
  );
}

export function googleDriveSupported(): boolean {
  return true;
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
    clientSecret: import.meta.env.VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_SECRET?.trim(),
    pickFiles,
    foldersOnly,
  });
  session = {
    accessToken: result.accessToken,
    expiresAt: Date.now() + (result.expiresIn - 60) * 1000,
  };
  return result;
}

export async function authorizeGoogleDrive(): Promise<string> {
  if (session && session.expiresAt > Date.now()) return session.accessToken;
  return (await authenticate(false)).accessToken;
}

/** Google performs sign-in and file selection in one system-browser flow. */
export async function selectGoogleDriveFiles(foldersOnly = false): Promise<{
  accessToken: string;
  docs: google.picker.DocumentObject[];
}> {
  const result = await authenticate(true, foldersOnly);
  return {
    accessToken: result.accessToken,
    docs: result.pickedFileIds.map((id) => ({
      id,
      mimeType: foldersOnly ? "application/vnd.google-apps.folder" : "",
    })),
  };
}

export async function disconnectGoogleDrive(): Promise<void> {
  const previous = session;
  session = undefined;
  if (!previous) return;
  const response = await googleDriveFetch(
    "https://oauth2.googleapis.com/revoke",
    {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: new URLSearchParams({ token: previous.accessToken }).toString(),
    },
  );
  if (!response.ok && response.status !== 400)
    throw new Error("Không thu hồi được quyền Google Drive. Hãy thử lại.");
}

async function withSession<T>(action: () => Promise<T>): Promise<T> {
  try {
    return await action();
  } catch (error) {
    // Re-authorize on the next explicit action, including when Google revokes a token early.
    session = undefined;
    throw error;
  }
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
