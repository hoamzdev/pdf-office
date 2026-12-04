import { fetch } from "@tauri-apps/plugin-http";

/** Native HTTP avoids webview CORS restrictions, including upload-session headers. */
export function googleDriveFetch(
  url: string,
  init?: RequestInit,
): Promise<Response> {
  const parsed = new URL(url);
  if (
    parsed.protocol !== "https:" ||
    !["www.googleapis.com", "oauth2.googleapis.com"].includes(parsed.hostname)
  ) {
    return Promise.reject(new Error("Địa chỉ Google Drive không hợp lệ."));
  }
  return fetch(url, { ...init, redirect: "error" });
}
