/**
 * Build-time server lock for the desktop app.
 *
 * When VITE_DESKTOP_LOCK_SERVER=true, the app always connects to
 * VITE_DESKTOP_BACKEND_URL: the server-selection screen is skipped, the user
 * cannot change servers, and the server URL is never shown in the UI.
 */
const lockEnabled =
  String(import.meta.env.VITE_DESKTOP_LOCK_SERVER ?? "")
    .trim()
    .toLowerCase() === "true";

const backendUrl = String(import.meta.env.VITE_DESKTOP_BACKEND_URL ?? "")
  .trim()
  .replace(/\/+$/, "");

/** Locked server URL, or "" when the build is not locked. */
export const LOCKED_SERVER_URL: string =
  lockEnabled && backendUrl ? backendUrl : "";

export const isServerLockedByBuild = (): boolean => LOCKED_SERVER_URL !== "";
