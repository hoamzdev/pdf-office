import { useEffect, useState } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";
import { useTranslation } from "react-i18next";
import AuthLayout from "@editor/routes/authShared/AuthLayout";
import ErrorMessage from "@editor/auth/ui/ErrorMessage";
import OAuthButtons from "@editor/auth/ui/OAuthButtons";
import SignupForm from "@editor/routes/signup/SignupForm";
import {
  SignupFieldErrors,
  useSignupFormValidation,
} from "@editor/routes/signup/SignupFormValidation";
import NavigationLink from "@editor/routes/login/NavigationLink";
import { isSafePostLoginRedirect } from "@editor/auth";
import {
  setPostLoginRedirectPath,
  springAuth,
} from "@editor/auth/spring/springAuthClient";
import { useAuth } from "@editor/auth/UseSession";
import { useSpringLogin } from "@editor/auth/ui/useSpringLogin";
import { useBackendProbe } from "@editor/hooks/useBackendProbe";
import { EDITOR_BASENAME } from "@editor/routes/editorBasename";
import { BASE_PATH, withBasePath } from "@editor/constants/app";
import { clearSignedOutFlag } from "@editor/auth/ssoAutoLogin";
import { useDocumentMeta } from "@editor/hooks/useDocumentMeta";
import { LoadingFallback } from "@editor/components/shared/LoadingFallback";
import loginHeader from "@editor/assets/brand/modern-logo/LoginLightModeHeader.svg";

export default function Signup() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const { session, loading } = useAuth();
  const backendProbe = useBackendProbe();
  const { validateSignupForm } = useSignupFormValidation();

  const [username, setUsername] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [fieldErrors, setFieldErrors] = useState<SignupFieldErrors>({});
  const [error, setError] = useState<string | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);

  const fromParam = searchParams.get("from");
  const safeFrom = (() => {
    if (!fromParam) return null;
    try {
      const decoded = decodeURIComponent(fromParam);
      return isSafePostLoginRedirect(decoded) ? decoded : null;
    } catch {
      return isSafePostLoginRedirect(fromParam) ? fromParam : null;
    }
  })();

  const loginState = useSpringLogin({
    ready: backendProbe.status === "up",
    redirectTo: `${BASE_PATH}/auth/callback`,
    onSignInStart: clearSignedOutFlag,
    onBeforeOAuth: () => {
      if (safeFrom) {
        setPostLoginRedirectPath(safeFrom);
      }
    },
  });

  useEffect(() => {
    if (!loading && session) {
      navigate(safeFrom ?? EDITOR_BASENAME, { replace: true });
    }
  }, [loading, session, navigate, safeFrom]);

  useDocumentMeta({
    title: `${t("signup.signUp", "Sign up")} - PDF Tools`,
    description: t(
      "app.description",
      "A free, private PDF editor you can run on any infrastructure.",
    ),
  });

  if (loading || session) {
    return <LoadingFallback />;
  }

  const handleSubmit = async () => {
    setError(null);
    const validation = validateSignupForm(
      email,
      password,
      confirmPassword,
      username,
    );
    if (!validation.isValid) {
      setFieldErrors(validation.fieldErrors ?? {});
      if (validation.error) setError(validation.error);
      return;
    }
    setFieldErrors({});
    setIsSubmitting(true);
    try {
      clearSignedOutFlag();
      const res = await springAuth.register({
        username: username.trim(),
        email: email.trim(),
        password,
      });
      if (res.error) {
        setError(res.error.message);
        return;
      }
      navigate(safeFrom ?? EDITOR_BASENAME, { replace: true });
    } finally {
      setIsSubmitting(false);
    }
  };

  const loginTarget = safeFrom
    ? `/login?from=${encodeURIComponent(safeFrom)}`
    : "/login";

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

      <ErrorMessage error={error || loginState.error} />

      {loginState.hasProviders && (
        <>
          <OAuthButtons
            onProviderClick={loginState.signInWithProvider}
            isSubmitting={isSubmitting || loginState.isSubmitting}
            layout="fullwidth"
            enabledProviders={loginState.providers}
            ctaPrefix={t("signup.continueWith", "Continue with")}
          />
          <div className="auth-or-divider">
            <span className="auth-or-divider__rule" aria-hidden />
            <span className="auth-or-divider__label">
              {t("signup.or", "or")}
            </span>
            <span className="auth-or-divider__rule" aria-hidden />
          </div>
        </>
      )}

      <SignupForm
        name={username}
        setName={setUsername}
        email={email}
        setEmail={setEmail}
        password={password}
        setPassword={setPassword}
        confirmPassword={confirmPassword}
        setConfirmPassword={setConfirmPassword}
        onSubmit={handleSubmit}
        isSubmitting={isSubmitting}
        fieldErrors={fieldErrors}
        showName={true}
        showTerms={false}
      />

      <NavigationLink
        onClick={() => navigate(loginTarget)}
        text={t("signup.alreadyHaveAccount", "Already have an account? Sign in")}
        isDisabled={isSubmitting}
      />
    </AuthLayout>
  );
}
