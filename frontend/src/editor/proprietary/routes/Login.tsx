import { useEffect, useMemo, useRef, useState } from "react";
import {
  type Location,
  Navigate,
  useLocation,
  useNavigate,
  useSearchParams,
} from "react-router-dom";
import { Button } from "@editor/ui/Button";
import { isSafePostLoginRedirect } from "@editor/auth";
import {
  setPostLoginRedirectPath,
  consumePostLoginRedirectPath,
} from "@editor/auth/spring/springAuthClient";
import { useAuth } from "@editor/auth/UseSession";
import { useAppConfig } from "@editor/contexts/AppConfigContext";
import { useTranslation } from "react-i18next";
import { useDocumentMeta } from "@editor/hooks/useDocumentMeta";
import AuthLayout from "@editor/routes/authShared/AuthLayout";
import { useBackendProbe } from "@editor/hooks/useBackendProbe";
import { EDITOR_BASENAME } from "@editor/routes/editorBasename";
import { BASE_PATH, withBasePath } from "@editor/constants/app";
import { updateSupportedLanguages } from "@editor/i18n";
import SpringLoginForm from "@editor/auth/ui/SpringLoginForm";
import NavigationLink from "@editor/routes/login/NavigationLink";
import { useSpringLogin } from "@editor/auth/ui/useSpringLogin";
import {
  clearSignedOutFlag,
  isSsoAutoLoginAllowed,
  recordSsoAutoLoginAttempt,
  recordSsoAutoLoginError,
  resetSsoAutoLoginCounts,
} from "@editor/auth/ssoAutoLogin";
import { LoadingFallback } from "@editor/components/shared/LoadingFallback";
import loginHeader from "@editor/assets/brand/modern-logo/LoginLightModeHeader.svg";

export default function Login() {
  const navigate = useNavigate();
  const location = useLocation();
  const [searchParams] = useSearchParams();
  const { session, loading } = useAuth();
  const safePath = (path: unknown): string | null =>
    isSafePostLoginRedirect(path) ? path : null;

  const resolveReturnPath = (): string | null => {
    const fromState = (location.state as { from?: Partial<Location> } | null)
      ?.from;
    if (fromState?.pathname) {
      return safePath(
        fromState.pathname + (fromState.search ?? "") + (fromState.hash ?? ""),
      );
    }
    const fromQuery = searchParams.get("from");
    if (!fromQuery) return null;
    try {
      return safePath(decodeURIComponent(fromQuery));
    } catch {
      return safePath(fromQuery);
    }
  };
  const { refetch } = useAppConfig();
  const { t } = useTranslation();
  const [successMessage, setSuccessMessage] = useState<string | null>(null);
  const [showEmailForm, setShowEmailForm] = useState(true);
  const [_enableLogin, setEnableLogin] = useState<boolean | null>(null);
  const [ssoAutoLogin, setSsoAutoLogin] = useState(false);
  const backendProbe = useBackendProbe();
  const [loginConfigLoaded, setLoginConfigLoaded] = useState(false);
  const loginDisabled =
    backendProbe.loginDisabled === true || _enableLogin === false;
  const autoLoginAttempted = useRef(false);
  const autoLoginErrorRecorded = useRef(false);

  const errorFromState = (location.state as { error?: string } | null)?.error;
  const errorFromQuery = useMemo(() => {
    if (!searchParams) {
      return null;
    }
    const errorParamKeys = [
      "error",
      "error_description",
      "error_code",
      "sso_error",
      "oauth_error",
      "saml_error",
      "login_error",
    ];
    for (const key of errorParamKeys) {
      const value = searchParams.get(key);
      if (value) {
        return value;
      }
    }
    for (const [key, value] of searchParams.entries()) {
      if (key.toLowerCase().includes("error")) {
        return value || "Single sign-on failed. Please try again.";
      }
    }
    return null;
  }, [searchParams]);

  const hasSsoLoginError = Boolean(errorFromState || errorFromQuery);
  const skipSsoAutoLogin = searchParams.has("all");

  const login = useSpringLogin({
    ready: backendProbe.status === "up" || backendProbe.loginDisabled,
    redirectTo: `${BASE_PATH}/auth/callback`,
    onSignInStart: clearSignedOutFlag,
    onBeforeOAuth: () => {
      const returnPath = resolveReturnPath();
      if (returnPath) {
        setPostLoginRedirectPath(returnPath);
      }
    },
    onConfigLoaded: (data) => {
      if (data.enableLogin === false) {
        navigate(EDITOR_BASENAME);
        return;
      }
      setEnableLogin(data.enableLogin ?? true);
      setSsoAutoLogin(Boolean(data.ssoAutoLogin));
      setLoginConfigLoaded(true);
      if (data.languages || data.defaultLocale) {
        updateSupportedLanguages(data.languages, data.defaultLocale);
      }
    },
  });

  const isSsoOnlyMode = !login.isUserPassAllowed;
  const awaitsPasswordSignIn =
    login.isUserPassAllowed && searchParams.has("messageType");

  useEffect(() => {
    if (backendProbe.status === "up" || backendProbe.loginDisabled) {
      return;
    }
    const tick = async () => {
      const result = await backendProbe.probe();
      if (result.status === "up") {
        await refetch();
        if (loginDisabled) {
          navigate(EDITOR_BASENAME, { replace: true });
        }
      }
    };
    const intervalId = window.setInterval(() => {
      void tick();
    }, 5000);
    return () => window.clearInterval(intervalId);
  }, [
    backendProbe.status,
    backendProbe.loginDisabled,
    backendProbe.probe,
    refetch,
    navigate,
    loginDisabled,
  ]);

  // Redirect immediately if user has valid session
  useEffect(() => {
    if (loading) return;
    if (!session) return;
    resetSsoAutoLoginCounts();
    const stashed = consumePostLoginRedirectPath();
    const returnPath = resolveReturnPath() ?? stashed;
    navigate(returnPath ?? EDITOR_BASENAME, { replace: true });
  }, [session, loading, navigate, location.state, searchParams]);

  useEffect(() => {
    if (backendProbe.loginDisabled) {
      const id = setTimeout(
        () => navigate(EDITOR_BASENAME, { replace: true }),
        0,
      );
      return () => clearTimeout(id);
    }
  }, [backendProbe.loginDisabled, navigate]);

  useEffect(() => {
    const userPassAllowed =
      login.loginMethod === "all" || login.loginMethod === "normal";
    setShowEmailForm(userPassAllowed);
  }, [login.loginMethod]);

  useEffect(() => {
    if (autoLoginAttempted.current) {
      return;
    }

    if (
      !ssoAutoLogin ||
      loginDisabled ||
      loading ||
      session ||
      backendProbe.status !== "up"
    ) {
      return;
    }

    if (
      skipSsoAutoLogin ||
      awaitsPasswordSignIn ||
      hasSsoLoginError ||
      !isSsoAutoLoginAllowed()
    ) {
      return;
    }

    if (login.providers.length !== 1) {
      return;
    }

    autoLoginAttempted.current = true;
    if (!recordSsoAutoLoginAttempt()) {
      return;
    }
    void login.signInWithProvider(login.providers[0]);
  }, [
    ssoAutoLogin,
    loginDisabled,
    loading,
    session,
    backendProbe.status,
    login.loginMethod,
    login.providers,
    login.signInWithProvider,
    hasSsoLoginError,
    skipSsoAutoLogin,
    awaitsPasswordSignIn,
  ]);

  useEffect(() => {
    try {
      const emailFromQuery = searchParams.get("email");
      if (emailFromQuery) {
        login.setEmail(emailFromQuery);
      }

      const expired = searchParams.get("expired");
      if (expired === "true") {
        login.setError(
          t(
            "login.sessionExpired",
            "Your session has expired. Please sign in again.",
          ),
        );
      }

      const messageType = searchParams.get("messageType");
      if (messageType) {
        switch (messageType) {
          case "accountCreated":
            setSuccessMessage(
              t(
                "login.accountCreatedSuccess",
                "Account created successfully! You can now sign in.",
              ),
            );
            break;
          case "passwordChanged":
            setSuccessMessage(
              t(
                "login.passwordChangedSuccess",
                "Password changed successfully! Please sign in with your new password.",
              ),
            );
            break;
          case "credsUpdated":
            setSuccessMessage(
              t(
                "login.credentialsUpdated",
                "Your credentials have been updated. Please sign in again.",
              ),
            );
            break;
        }
      }

      if (errorFromState) {
        login.setError(errorFromState);
      } else if (errorFromQuery) {
        login.setError(errorFromQuery);
      }

      if (hasSsoLoginError && !autoLoginErrorRecorded.current) {
        recordSsoAutoLoginError();
        autoLoginErrorRecorded.current = true;
      }
    } catch (_) {
      // ignore
    }
  }, [
    searchParams,
    t,
    errorFromState,
    errorFromQuery,
    hasSsoLoginError,
    login.setEmail,
    login.setError,
  ]);

  const baseUrl = window.location.origin + BASE_PATH;

  useDocumentMeta({
    title: `${t("login.title", "Sign in")} - PDF Tools`,
    description: t(
      "app.description",
      "A free, private PDF editor you can run on any infrastructure.",
    ),
    ogTitle: `${t("login.title", "Sign in")} - PDF Tools`,
    ogDescription: t(
      "app.description",
      "A free, private PDF editor you can run on any infrastructure.",
    ),
    ogImage: `${baseUrl}/og_images/home.png`,
    ogUrl: `${window.location.origin}${window.location.pathname}`,
  });

  if (loginDisabled) {
    return <Navigate to={EDITOR_BASENAME} replace />;
  }

  if (loading || session || backendProbe.loading) {
    return <LoadingFallback />;
  }

  if (backendProbe.status !== "up" && !loginDisabled) {
    const handleRetry = async () => {
      const result = await backendProbe.probe();
      if (result.status === "up") {
        await refetch();
        navigate("/", { replace: true });
      }
    };
    return (
      <AuthLayout>
        <div className="auth-logo-block">
          <img
            src={loginHeader}
            alt="PDF Tools"
            className="auth-logo-header auth-logo-header--light"
          />
          <img
            src={withBasePath("/modern-logo/LoginDarkModeHeader.svg")}
            alt="PDF Tools"
            className="auth-logo-header auth-logo-header--dark"
          />
        </div>
        <div
          className="auth-section"
          style={{
            padding: "1.5rem",
            marginTop: "1rem",
            borderRadius: "0.75rem",
            backgroundColor:
              "color-mix(in srgb, var(--c-primary) 8%, transparent)",
            border:
              "1px solid color-mix(in srgb, var(--c-primary) 20%, transparent)",
          }}
        >
          <p style={{ margin: "0 0 0.75rem 0", color: "var(--c-text)" }}>
            {t(
              "backendStartup.unreachable",
              "The application cannot currently connect to the backend. Verify the backend status and network connectivity, then try again.",
            )}
          </p>
          <Button
            type="button"
            onClick={handleRetry}
            className="auth-cta-button px-4 py-[0.75rem] rounded-[0.625rem] text-base font-semibold mt-5 border-0 cursor-pointer"
            style={{ width: "fit-content" }}
          >
            {t("backendStartup.retry", "Retry")}
          </Button>
        </div>
      </AuthLayout>
    );
  }

  if (!loginConfigLoaded) {
    return <LoadingFallback />;
  }

  const returnPath = resolveReturnPath();
  const signupTarget = returnPath
    ? `/signup?from=${encodeURIComponent(returnPath)}`
    : "/signup";

  return (
    <AuthLayout>
      <SpringLoginForm
        state={login}
        logoSrc={loginHeader}
        logoDarkSrc={withBasePath("/modern-logo/LoginDarkModeHeader.svg")}
        logoAlt="PDF Tools"
        showEmailForm={showEmailForm}
        oauthCtaPrefix={
          isSsoOnlyMode ? t("login.signInWith", "Sign in with") : undefined
        }
        oauthUseNewStyle={isSsoOnlyMode}
        aboveError={
          successMessage ? (
            <div
              style={{
                padding: "1rem",
                marginBottom: "1rem",
                backgroundColor:
                  "color-mix(in srgb, var(--c-success) 10%, transparent)",
                border:
                  "1px solid color-mix(in srgb, var(--c-success) 30%, transparent)",
                borderRadius: "0.5rem",
                color: "var(--color-green-dark)",
              }}
            >
              <p
                style={{
                  margin: 0,
                  fontSize: "0.875rem",
                  textAlign: "center",
                }}
              >
                {successMessage}
              </p>
            </div>
          ) : undefined
        }
        footer={
          login.isUserPassAllowed ? (
            <NavigationLink
              onClick={() => navigate(signupTarget)}
              text={t("login.createAccount", "Don't have an account? Sign up")}
            />
          ) : undefined
        }
      />
    </AuthLayout>
  );
}
