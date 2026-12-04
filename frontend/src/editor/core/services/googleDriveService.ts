/// <reference types="google.accounts" />
/// <reference types="google.picker" />
/// <reference types="gapi" />
import i18next from "i18next";
import { googleDriveFetch } from "@editor/services/googleDriveTransport";

const SCOPES = [
  "https://www.googleapis.com/auth/drive.readonly",
  "https://www.googleapis.com/auth/drive.file",
] as const;
const SCOPE = SCOPES.join(" ");
const API = "https://www.googleapis.com/drive/v3/files";
export const GOOGLE_DRIVE_FOLDER_MIME = "application/vnd.google-apps.folder";
const FOLDER = GOOGLE_DRIVE_FOLDER_MIME;
export const googleDriveNeedsBrowserPreparation = true;

export interface GoogleDriveItem {
  id: string;
  name: string;
  mimeType: string;
  modifiedTime?: string;
  size?: string;
  iconLink?: string;
  webViewLink?: string;
  resourceKey?: string;
}

export interface GoogleDriveListResult {
  files: GoogleDriveItem[];
  nextPageToken?: string;
}

export function googleDriveConfigured(): boolean {
  // The in-app file browser uses Drive REST + OAuth; Picker credentials are
  // only needed by the optional Google Picker below.
  return Boolean(import.meta.env.VITE_GOOGLE_DRIVE_CLIENT_ID?.trim());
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
    if (typeof google === "undefined" || !google.accounts?.oauth2) {
      await loadScript("https://accounts.google.com/gsi/client");
    }
  })().catch((error) => {
    preparation = undefined;
    throw error;
  });
  return preparation;
}

async function prepareGooglePicker(): Promise<void> {
  if (
    !import.meta.env.VITE_GOOGLE_DRIVE_API_KEY?.trim() ||
    !import.meta.env.VITE_GOOGLE_DRIVE_APP_ID?.trim()
  ) {
    throw new Error("Google Picker requires an API key and app ID.");
  }
  if (typeof gapi === "undefined") {
    await loadScript("https://apis.google.com/js/api.js");
  }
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
}

/** Call directly from a click, after prepareGoogleDrive, to preserve popup permission. */
export async function authorizeGoogleDrive(): Promise<string> {
  await prepareGoogleDrive();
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
          !google.accounts.oauth2.hasGrantedAllScopes(response, ...SCOPES)
        ) {
          reject(
            new Error(
              i18next.t(
                "googleDrive.browsePermissionDenied",
                "Chưa được cấp đủ quyền Google Drive. Hãy kết nối lại và cấp cả quyền xem file trên Drive và lưu file của ứng dụng.",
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

export function isGoogleDriveConnected(): boolean {
  return Boolean(token && token.expiresAt > Date.now());
}

export function disconnectGoogleDrive(): void {
  const previous = token;
  token = undefined;
  if (previous) google.accounts.oauth2.revoke(previous.value, () => {});
}

export async function pickGoogleDriveFiles(
  accessToken: string,
  foldersOnly = false,
): Promise<google.picker.DocumentObject[]> {
  await prepareGooglePicker();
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
  const body = (await response.json().catch(() => undefined)) as
    | {
        error?: {
          errors?: { reason?: string }[];
          details?: { reason?: string }[];
        };
      }
    | undefined;
  const reasons = [
    ...(body?.error?.errors ?? []),
    ...(body?.error?.details ?? []),
  ].map((entry) => entry.reason);
  if (
    reasons.some(
      (reason) =>
        reason === "accessNotConfigured" || reason === "SERVICE_DISABLED",
    )
  ) {
    throw new Error(
      i18next.t(
        "googleDrive.apiDisabled",
        "Google Drive API chưa được bật cho dự án Google Cloud này. Hãy bật Google Drive API rồi thử lại.",
      ),
    );
  }
  if (
    reasons.some(
      (reason) =>
        reason === "insufficientPermissions" ||
        reason === "ACCESS_TOKEN_SCOPE_INSUFFICIENT",
    )
  ) {
    throw new Error(
      i18next.t(
        "googleDrive.insufficientScope",
        "Thiếu quyền đọc Google Drive. Hãy ngắt kết nối rồi kết nối lại và cấp quyền xem file trên Drive.",
      ),
    );
  }
  if (response.status === 403) {
    throw new Error(
      i18next.t(
        "googleDrive.forbidden",
        "Google Drive từ chối truy cập (403). Kiểm tra quyền của tài khoản và quyền truy cập file hoặc thư mục này.",
      ),
    );
  }
  throw new Error(
    i18next.t(
      "googleDrive.requestFailed",
      `Không tải được dữ liệu Google Drive (HTTP ${response.status}). Vui lòng thử lại.`,
    ),
  );
}

export async function listGoogleDriveFiles(
  accessToken: string,
  options: {
    folderId?: string;
    search?: string;
    pageToken?: string;
    foldersOnly?: boolean;
  } = {},
): Promise<GoogleDriveListResult> {
  const clauses: string[] = ["trashed = false"];
  const trimmedSearch = options.search?.trim();
  if (trimmedSearch) {
    const escaped = trimmedSearch.replace(/\\/g, "\\\\").replace(/'/g, "\\'");
    clauses.push(`name contains '${escaped}'`);
  } else {
    const parent = (options.folderId || "root").replace(/'/g, "\\'");
    clauses.push(`'${parent}' in parents`);
  }
  if (options.foldersOnly) {
    clauses.push(`mimeType = '${FOLDER}'`);
  }
  const params = new URLSearchParams({
    q: clauses.join(" and "),
    orderBy: "folder,modifiedTime desc",
    pageSize: "100",
    fields:
      "nextPageToken,files(id,name,mimeType,modifiedTime,size,iconLink,webViewLink,resourceKey)",
    supportsAllDrives: "true",
    includeItemsFromAllDrives: "true",
  });
  if (options.pageToken) params.set("pageToken", options.pageToken);
  const response = await driveRequest(
    `${API}?${params.toString()}`,
    accessToken,
  );
  const data = (await response.json()) as {
    files?: GoogleDriveItem[];
    nextPageToken?: string;
  };
  return {
    files: data.files ?? [],
    nextPageToken: data.nextPageToken,
  };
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
