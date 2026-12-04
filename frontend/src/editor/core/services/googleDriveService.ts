/// <reference types="google.accounts" />
/// <reference types="google.picker" />
/// <reference types="gapi" />
import i18next from "i18next";
import { googleDriveFetch } from "@editor/services/googleDriveTransport";

const SCOPE = "https://www.googleapis.com/auth/drive.file";
const API = "https://www.googleapis.com/drive/v3/files";
const FOLDER = "application/vnd.google-apps.folder";
export const googleDriveNeedsBrowserPreparation = true;

export function googleDriveConfigured(): boolean {
  return Boolean(
    import.meta.env.VITE_GOOGLE_DRIVE_CLIENT_ID?.trim() &&
    import.meta.env.VITE_GOOGLE_DRIVE_API_KEY?.trim() &&
    import.meta.env.VITE_GOOGLE_DRIVE_APP_ID?.trim(),
  );
}

export function googleDriveSupported(): boolean {
  // Google's web picker cannot run inside a native webview.
  return !("__TAURI_INTERNALS__" in window);
}

let preparation: Promise<void> | undefined;
let token: { value: string; expiresAt: number } | undefined;

function loadScript(src: string): Promise<void> {
  return new Promise((resolve, reject) => {
    const script = document.createElement("script");
    const timer = window.setTimeout(() => fail(), 20000);
    const fail = () => {
      window.clearTimeout(timer);
      script.remove();
      reject(
        new Error(
          i18next.t(
            "googleDrive.loadFailed",
            "Không tải được Google Drive. Kiểm tra kết nối rồi thử lại.",
          ),
        ),
      );
    };
    script.src = src;
    script.async = true;
    script.onload = () => {
      window.clearTimeout(timer);
      resolve();
    };
    script.onerror = fail;
    document.head.append(script);
  });
}

export function prepareGoogleDrive(): Promise<void> {
  if (!googleDriveConfigured()) {
    return Promise.reject(
      new Error(
        i18next.t(
          "googleDrive.notConfigured",
          "Google Drive chưa được cấu hình. Liên hệ quản trị viên để bật tính năng này.",
        ),
      ),
    );
  }
  if (!googleDriveSupported()) {
    return Promise.reject(
      new Error(
        i18next.t(
          "googleDrive.webOnly",
          "Hãy dùng bản web của HVH PDF để kết nối Google Drive.",
        ),
      ),
    );
  }
  preparation ??= (async () => {
    await Promise.all([
      typeof google !== "undefined" && google.accounts?.oauth2
        ? Promise.resolve()
        : loadScript("https://accounts.google.com/gsi/client"),
      typeof gapi !== "undefined"
        ? Promise.resolve()
        : loadScript("https://apis.google.com/js/api.js"),
    ]);
    await new Promise<void>((resolve, reject) => {
      gapi.load("picker", {
        callback: resolve,
        onerror: () =>
          reject(
            new Error(
              i18next.t(
                "googleDrive.loadFailed",
                "Không tải được Google Drive. Kiểm tra kết nối rồi thử lại.",
              ),
            ),
          ),
        timeout: 20000,
        ontimeout: () =>
          reject(
            new Error(
              i18next.t(
                "googleDrive.loadFailed",
                "Không tải được Google Drive. Kiểm tra kết nối rồi thử lại.",
              ),
            ),
          ),
      });
    });
  })().catch((error) => {
    preparation = undefined;
    throw error;
  });
  return preparation;
}

/** Call directly from a click, after prepareGoogleDrive, to preserve popup permission. */
export function authorizeGoogleDrive(): Promise<string> {
  if (token && token.expiresAt > Date.now())
    return Promise.resolve(token.value);
  return new Promise((resolve, reject) => {
    const client = google.accounts.oauth2.initTokenClient({
      client_id: import.meta.env.VITE_GOOGLE_DRIVE_CLIENT_ID.trim(),
      scope: SCOPE,
      include_granted_scopes: false,
      callback: (response) => {
        if (
          response.error ||
          !google.accounts.oauth2.hasGrantedAllScopes(response, SCOPE)
        ) {
          reject(
            new Error(
              i18next.t(
                "googleDrive.permissionDenied",
                "Bạn chưa cấp quyền truy cập Google Drive.",
              ),
            ),
          );
          return;
        }
        // Keep credentials in memory only; require another click after expiry.
        token = {
          value: response.access_token,
          expiresAt: Date.now() + (Number(response.expires_in) - 60) * 1000,
        };
        resolve(token.value);
      },
      error_callback: () =>
        reject(
          new Error(
            i18next.t(
              "googleDrive.popupFailed",
              "Không thể đăng nhập Google Drive. Cho phép cửa sổ bật lên rồi thử lại.",
            ),
          ),
        ),
    });
    client.requestAccessToken({ prompt: "select_account" });
  });
}

export function disconnectGoogleDrive(): void {
  const previous = token;
  token = undefined;
  if (previous) google.accounts.oauth2.revoke(previous.value, () => {});
}

export function pickGoogleDriveFiles(
  accessToken: string,
  foldersOnly = false,
): Promise<google.picker.DocumentObject[]> {
  return new Promise((resolve, reject) => {
    const view = new google.picker.DocsView(google.picker.ViewId.DOCS)
      .setIncludeFolders(true)
      .setMode(google.picker.DocsViewMode.LIST)
      .setSelectFolderEnabled(foldersOnly);
    if (foldersOnly) view.setMimeTypes(FOLDER);
    const builder = new google.picker.PickerBuilder()
      .addView(view)
      .setOAuthToken(accessToken)
      .setDeveloperKey(import.meta.env.VITE_GOOGLE_DRIVE_API_KEY.trim())
      .setAppId(import.meta.env.VITE_GOOGLE_DRIVE_APP_ID.trim())
      .setOrigin(window.location.origin)
      .setLocale(i18next.resolvedLanguage?.startsWith("vi") ? "vi" : "en")
      .setCallback((result) => {
        if (result.action === google.picker.Action.PICKED) {
          const docs = (result.docs ?? []).filter((doc) =>
            foldersOnly ? doc.mimeType === FOLDER : doc.mimeType !== FOLDER,
          );
          picker.dispose();
          resolve(docs);
        } else if (result.action === google.picker.Action.CANCEL) {
          picker.dispose();
          resolve([]);
        } else if (result.action === "error") {
          picker.dispose();
          reject(
            new Error(
              i18next.t(
                "googleDrive.pickerFailed",
                "Không mở được Google Drive. Kiểm tra cấu hình và thử lại.",
              ),
            ),
          );
        }
      });
    if (!foldersOnly)
      builder.enableFeature(google.picker.Feature.MULTISELECT_ENABLED);
    const picker = builder.build();
    picker.setVisible(true);
  });
}

export async function selectGoogleDriveFiles(foldersOnly = false): Promise<{
  accessToken: string;
  docs: google.picker.DocumentObject[];
}> {
  const accessToken = await authorizeGoogleDrive();
  return {
    accessToken,
    docs: await pickGoogleDriveFiles(accessToken, foldersOnly),
  };
}

async function driveRequest(
  url: string,
  accessToken: string,
  init: RequestInit = {},
): Promise<Response> {
  const headers = new Headers(init.headers);
  headers.set("Authorization", `Bearer ${accessToken}`);
  const response = await googleDriveFetch(url, {
    ...init,
    headers,
    credentials: "omit",
  });
  if (response.ok) return response;
  if (response.status === 401) {
    token = undefined;
    throw new Error(
      i18next.t(
        "googleDrive.expired",
        "Phiên Google Drive đã hết hạn. Hãy thử lại để kết nối lại.",
      ),
    );
  }
  throw new Error(
    i18next.t(
      "googleDrive.requestFailed",
      "Google Drive không thể hoàn tất yêu cầu ({{status}}). Kiểm tra quyền truy cập và thử lại.",
      { status: response.status },
    ),
  );
}

/** Workspace documents are exported to PDF before opening in HVH. */
export async function downloadGoogleDriveFile(
  doc: google.picker.DocumentObject,
  accessToken: string,
): Promise<File> {
  const id = encodeURIComponent(doc.id);
  const resourceKey = doc.resourceKey;
  const headers = resourceKey
    ? { "X-Goog-Drive-Resource-Keys": `${doc.id}/${resourceKey}` }
    : undefined;
  const metadataResponse = await driveRequest(
    `${API}/${id}?fields=name,mimeType,modifiedTime,capabilities(canDownload)&supportsAllDrives=true`,
    accessToken,
    { headers },
  );
  const metadata = (await metadataResponse.json()) as {
    name: string;
    mimeType: string;
    modifiedTime?: string;
    capabilities?: { canDownload?: boolean };
  };
  if (metadata.capabilities?.canDownload === false)
    throw new Error(
      i18next.t(
        "googleDrive.downloadDenied",
        "Chủ sở hữu không cho phép tải file này.",
      ),
    );
  const workspace = metadata.mimeType.startsWith(
    "application/vnd.google-apps.",
  );
  const exportable = [
    "document",
    "spreadsheet",
    "presentation",
    "drawing",
  ].some((kind) => metadata.mimeType === `application/vnd.google-apps.${kind}`);
  if (workspace && !exportable)
    throw new Error(
      i18next.t(
        "googleDrive.unsupported",
        "Loại tài liệu Google này chưa hỗ trợ mở trong HVH PDF.",
      ),
    );
  const response = await driveRequest(
    workspace
      ? `${API}/${id}/export?mimeType=application%2Fpdf`
      : `${API}/${id}?alt=media&supportsAllDrives=true`,
    accessToken,
    { headers },
  );
  const blob = await response.blob();
  return new File(
    [blob],
    workspace ? `${metadata.name.replace(/\.pdf$/i, "")}.pdf` : metadata.name,
    {
      type: workspace ? "application/pdf" : metadata.mimeType,
      lastModified: metadata.modifiedTime
        ? Date.parse(metadata.modifiedTime)
        : Date.now(),
    },
  );
}

/** Resumable protocol supports large PDFs without multipart encoding in memory. */
export async function uploadGoogleDriveFile(
  file: File,
  accessToken: string,
  folderId?: string,
): Promise<void> {
  const contentType = file.type || "application/octet-stream";
  const session = await driveRequest(
    "https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&supportsAllDrives=true&fields=id",
    accessToken,
    {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-Upload-Content-Type": contentType,
      },
      body: JSON.stringify({
        name: file.name,
        mimeType: contentType,
        ...(folderId ? { parents: [folderId] } : {}),
      }),
    },
  );
  const location = session.headers.get("Location");
  // Never forward an access token to a host supplied by an unexpected response.
  if (!location || new URL(location).origin !== "https://www.googleapis.com")
    throw new Error(
      i18next.t(
        "googleDrive.uploadFailed",
        "Không tạo được phiên tải lên Google Drive.",
      ),
    );
  await driveRequest(location, accessToken, {
    method: "PUT",
    headers: { "Content-Type": contentType },
    body: file,
  });
}
