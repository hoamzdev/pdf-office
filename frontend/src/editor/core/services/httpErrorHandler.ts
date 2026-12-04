// frontend/src/editor/core/services/httpErrorHandler.ts
import { alert } from "@editor/components/toast";
import {
  broadcastErroredFiles,
  extractErrorFileIds,
  normalizeAxiosErrorData,
} from "@editor/services/errorUtils";
import { showSpecialErrorToast } from "@editor/services/specialErrorToasts";
import axios from "axios";
import {
  clampText,
  extractAxiosErrorMessage,
} from "@editor/services/httpErrorUtils";
import { reportAccountLinkBlock } from "@editor/services/accountLinkBlock";
import { promptSignInToast } from "@editor/services/authPrompt";

// Module-scoped state to reduce global variable usage
const recentSpecialByEndpoint: Record<string, number> = {};
const SPECIAL_SUPPRESS_MS = 1500; // brief window to suppress generic duplicate after special toast

/**
 * Handles HTTP errors with toast notifications and file error broadcasting
 * Returns true if the error should be suppressed (deduplicated), false otherwise
 */
export async function handleHttpError(error: unknown): Promise<boolean> {
  const axiosError = axios.isAxiosError(error) ? error : undefined;
  if (axiosError?.response?.status === 402) {
    const body = await normalizeAxiosErrorData(axiosError.response.data).catch(
      () => undefined,
    );
    if (
      reportAccountLinkBlock(
        { status: 402, body },
        axiosError.config?.accountLinkBlockContext,
      )
    )
      return true;
  }
  const skipAuthRedirect = axiosError?.config?.skipAuthRedirect === true;
  // Check if this error should skip the global toast (component will handle it)
  if (axiosError?.config?.suppressErrorToast === true) {
    return false; // Don't show global toast, but continue rejection
  }

  // Handle 401 authentication errors without forcing a login redirect when unauthenticated entry is allowed
  const status: number | undefined = axiosError?.response?.status;
  if (status === 401) {
    const pathname = window.location.pathname;
    const isAuthPage =
      pathname.includes("/login") ||
      pathname.includes("/signup") ||
      pathname.includes("/auth/") ||
      pathname.includes("/invite/");

    try {
      localStorage.removeItem("hvh_jwt");
    } catch {
      // ignore storage access failures
    }

    if (isAuthPage || skipAuthRedirect) {
      console.debug("[httpErrorHandler] Suppressing 401 toast:", pathname);
      return true;
    }

    promptSignInToast();
    return true;
  }

  // Normalize response data ONCE, reuse for the message, ID extraction and special toasts
  const raw = axiosError?.response?.data;
  let normalized: unknown = raw;
  try {
    normalized = await normalizeAxiosErrorData(raw);
  } catch (e) {
    console.debug("normalizeAxiosErrorData", e);
  }

  // Tool calls ask for blobs, so read the message from the normalized body, not the raw blob.
  const { title, body } = extractAxiosErrorMessage(
    axiosError?.response
      ? {
          ...axiosError,
          response: { ...axiosError.response, data: normalized },
        }
      : error,
  );

  // 1) If server sends structured file IDs for failures, also mark them errored in UI
  try {
    const ids = extractErrorFileIds(normalized);
    if (ids && ids.length > 0) {
      broadcastErroredFiles(ids);
    }
  } catch (e) {
    console.debug("extractErrorFileIds", e);
  }

  // 2) Generic-vs-special dedupe by endpoint
  const url: string | undefined = axiosError?.config?.url;
  const now = Date.now();
  const isSpecial =
    status === 422 ||
    status === 409 || // often actionable conflicts
    /Failed files:/.test(body) ||
    /invalid\/corrupted file\(s\)/i.test(body);

  if (isSpecial && url) {
    recentSpecialByEndpoint[url] = now;
  }
  if (!isSpecial && url) {
    const last = recentSpecialByEndpoint[url] || 0;
    if (now - last < SPECIAL_SUPPRESS_MS) {
      return true; // Suppress this error (deduplicated)
    }
  }

  // 3) Show specialized friendly toasts if matched; otherwise show the generic one
  let rawString: string | undefined;
  try {
    rawString =
      typeof normalized === "string" ? normalized : JSON.stringify(normalized);
  } catch (e) {
    console.debug("extractErrorFileIds", e);
  }

  const handled = showSpecialErrorToast(rawString, { status });
  if (!handled) {
    const displayBody = clampText(body);
    alert({
      alertType: "error",
      title,
      body: displayBody,
      expandable: true,
      isPersistentPopup: false,
    });
  }

  return false; // Error was handled with toast, continue normal rejection
}
