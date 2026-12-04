import { useState, type ReactNode } from "react";
import {
  AccountAccessForm,
  type AuthMode,
} from "@editor/auth/ui/AccountAccessForm";
import type { SpringLoginState } from "@editor/auth/ui/useSpringLogin";
import { springAuth } from "@editor/auth/spring/springAuthClient";
import { clearSignedOutFlag } from "@editor/auth/ssoAutoLogin";

interface WebAccountAccessFormProps {
  state: SpringLoginState;
  initialMode?: AuthMode;
  notice?: ReactNode;
}

/** Browser transport; all visible controls are shared with desktop sign-in. */
export function WebAccountAccessForm({
  state,
  initialMode,
  notice,
}: WebAccountAccessFormProps) {
  const [registering, setRegistering] = useState(false);
  return (
    <AccountAccessForm
      initialMode={initialMode}
      initialEmail={state.email}
      notice={notice}
      loginMethod={state.loginMethod}
      providers={state.providers.map((path) => ({
        id: path.split("/").pop() || path,
        path,
      }))}
      onOAuthLogin={state.signInWithProvider}
      onLogin={(email, password) => state.signInWithEmail({ email, password })}
      onSendRegisterOtp={(email) => springAuth.sendRegistrationOtp(email)}
      onRegister={async (email, password, otpCode) => {
        setRegistering(true);
        state.setError(null);
        try {
          clearSignedOutFlag();
          const result = await springAuth.register({
            email,
            password,
            otpCode,
          });
          if (result.error) state.setError(result.error.message);
        } catch (error) {
          state.setError(
            error instanceof Error
              ? error.message
              : "Không thể đăng ký. Vui lòng thử lại.",
          );
        } finally {
          setRegistering(false);
        }
      }}
      mfaCode={state.mfaCode}
      setMfaCode={state.setMfaCode}
      requiresMfa={state.requiresMfa}
      loading={registering || state.isSubmitting}
      error={state.error}
      onClearError={() => state.setError(null)}
    />
  );
}
