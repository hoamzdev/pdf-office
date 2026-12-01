import { isAxiosError } from "axios";
import { handleHttpError as coreHandleHttpError } from "@editor-core/services/httpErrorHandler";
import { alert } from "@editor/components/toast";
import i18n from "@editor/i18n";

/**
 * Desktop authentication uses token refresh and the sign-in modal, so 401s must
 * never reach core's web login redirect. Permission failures are reported once
 * here; remaining errors delegate to core.
 */
export async function handleHttpError(error: unknown): Promise<boolean> {
  const status = isAxiosError(error) ? error.response?.status : undefined;

  if (status === 401) {
    return true; // Suppress toast — sign-in/refresh handles auth
  }

  if (isAxiosError(error) && error.config?.suppressErrorToast === true) {
    return false;
  }

  if (status === 403) {
    alert({
      alertType: "error",
      title: i18n.t("auth.accessDenied", "Access Denied"),
      body: i18n.t(
        "auth.insufficientPermissions",
        "You do not have permission to perform this action.",
      ),
      isPersistentPopup: false,
    });
    return true;
  }

  return coreHandleHttpError(error);
}
