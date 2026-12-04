import i18n from "i18next";
import { alert } from "@editor/components/toast";
import { stripBasePath, withBasePath } from "@editor/constants/app";
import { isSafePostLoginRedirect } from "@editor/services/postLoginRedirect";

const TAURI_SIGN_IN_EVENT = "hvh:open-sign-in";

/** True when login is enabled and the current visitor is unauthenticated/anonymous. */
export function isAuthGateActive(
  config: { enableLogin?: boolean } | null | undefined,
  user: unknown,
  isAnonymous: boolean,
): boolean {
  return config?.enableLogin === true && (!user || isAnonymous);
}

/**
 * Redirects to `/login` preserving `targetPath` (or the current route) in `?from=...` on web,
 * or opens the desktop sign-in modal inside Tauri.
 */
export function redirectToLogin(targetPath?: string): void {
  if (typeof window === "undefined") return;
  if ("__TAURI_INTERNALS__" in window) {
    window.dispatchEvent(new CustomEvent(TAURI_SIGN_IN_EVENT));
    return;
  }
  const returnPath =
    targetPath ??
    `${stripBasePath(window.location.pathname)}${window.location.search}${window.location.hash}`;
  const target = isSafePostLoginRedirect(returnPath)
    ? `/login?from=${encodeURIComponent(returnPath)}`
    : "/login";
  window.location.assign(withBasePath(target));
}

/** Shows a deduplicated sign-in prompt toast with a button to sign in. */
export function promptSignInToast(message?: string, targetPath?: string): void {
  alert({
    id: "auth-required-401",
    alertType: "warning",
    title: i18n.t("auth.signInRequiredTitle", "Sign in required"),
    body:
      message ??
      i18n.t("auth.signInToContinue", "Please sign in to use this feature."),
    buttonText: i18n.t("login.title", "Sign in"),
    buttonCallback: () => redirectToLogin(targetPath),
    isPersistentPopup: false,
  });
}
