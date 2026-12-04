import { useEffect, useRef } from "react";
import { useNavigate } from "react-router-dom";
import { EDITOR_BASENAME } from "@editor/routes/editorBasename";
import { useTranslation } from "react-i18next";
import {
  consumePostLoginRedirectPath,
  springAuth,
} from "@editor/auth/spring/springAuthClient";
import { handleAuthCallbackSuccess } from "@editor/extensions/authCallback";
import {
  hasSignedOutInThisTab,
  resetSsoAutoLoginCounts,
} from "@editor/auth/ssoAutoLogin";
import { AuthShell } from "@editor/auth/ui/AuthShell";
import { Spinner } from "@editor/ui/Spinner";
import { withBasePath } from "@editor/constants/app";
import "@editor/auth/ui/auth.css";
import loginHeader from "@editor/assets/brand/modern-logo/LoginLightModeHeader.svg";
import i18n from "@editor/i18n";

/**
 * OAuth Callback Handler
 *
 * This component is rendered after OAuth providers redirect back.
 * The backend issues an HttpOnly refresh cookie before redirecting here;
 * we exchange that cookie via POST /api/v1/auth/refresh for the JWT.
 */
export default function AuthCallback() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const processingRef = useRef(false);

  useEffect(() => {
    const startedAt = performance.now();
    const elapsed = () => `${(performance.now() - startedAt).toFixed(0)}ms`;

    const handleCallback = async () => {
      if (hasSignedOutInThisTab()) {
        navigate("/login", {
          replace: true,
          state: {
            error: i18n.t(
              "auth.callback.signedOut",
              "You have been signed out. Please sign in again.",
            ),
          },
        });
        return;
      }

      // Prevent double execution (React 18 Strict Mode + navigate dependency)
      if (processingRef.current) return;
      processingRef.current = true;

      try {
        if (window.location.hash) {
          window.history.replaceState(
            null,
            "",
            `${window.location.pathname}${window.location.search}`,
          );
        }

        const { data, error } = await springAuth.refreshSession();
        if (error || !data.session) {
          console.error(
            `[AuthCallback] Failed to exchange OAuth refresh cookie (${elapsed()}):`,
            error,
          );
          navigate("/login", {
            replace: true,
            state: {
              error: i18n.t(
                "auth.callback.missingToken",
                "OAuth login failed - no token received.",
              ),
            },
          });
          return;
        }
        window.dispatchEvent(new CustomEvent("jwt-available"));
        const sessionUser = data.session.user;
        const activeToken = data.session.access_token;

        await handleAuthCallbackSuccess(activeToken);
        resetSsoAutoLoginCounts();

        // Wait for all context providers to process jwt-available event
        // This prevents infinite render loop when coming from cross-domain SAML redirect
        await new Promise((resolve) => setTimeout(resolve, 100));

        const target = consumePostLoginRedirectPath() ?? EDITOR_BASENAME;
        console.info(
          `[AuthCallback] Authenticated ${sessionUser.username} in ${elapsed()}, navigating to ${target}`,
        );
        navigate(target, { replace: true });
      } catch (error) {
        console.error(
          `[AuthCallback] Authentication failed (${elapsed()}):`,
          error,
        );
        navigate("/login", {
          replace: true,
          state: {
            error: i18n.t(
              "auth.callback.oauthFailed",
              "OAuth login failed. Please try again.",
            ),
          },
        });
      }
    };

    handleCallback();
  }, []); // Empty deps - only run once on mount. navigate is stable, processingRef prevents double execution

  return (
    <AuthShell>
      <div className="auth-logo-block">
        <img
          src={loginHeader}
          alt="HVH PDF"
          className="auth-logo-header auth-logo-header--light"
        />
        <img
          src={withBasePath("/modern-logo/LoginDarkModeHeader.svg")}
          alt="HVH PDF"
          className="auth-logo-header auth-logo-header--dark"
        />
      </div>
      <h1 className="login-title" style={{ textAlign: "center" }}>
        {t("auth.callback.completing", "Completing authentication")}
      </h1>
      <p className="login-subtitle" style={{ textAlign: "center" }}>
        {t(
          "auth.callback.pleaseWait",
          "Please wait while we finish signing you in.",
        )}
      </p>
      <div
        style={{ display: "flex", justifyContent: "center", margin: "1rem 0" }}
      >
        <Spinner size="md" />
      </div>
      <p className="login-subtitle" style={{ textAlign: "center" }}>
        {t(
          "auth.callback.windowMayClose",
          "You can close this window once it completes.",
        )}
      </p>
    </AuthShell>
  );
}
