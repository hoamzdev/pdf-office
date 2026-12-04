import React, { useEffect, useState } from "react";
import { useTranslation } from "react-i18next";
import {
  PasswordInput,
  SegmentedControl,
  Stack,
  TextInput,
} from "@mantine/core";
import { Icon } from "@editor/ui/Icon";
import { Logo } from "@editor/ui/Logo";
import { ProviderMark } from "@editor/auth/ui/ProviderMark";
import ErrorMessage from "@editor/auth/ui/ErrorMessage";
import { Button } from "@editor/ui/Button";
import "@editor/auth/ui/auth.css";
import "@editor/auth/ui/accountAccess.css";

const EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

export type AuthMode = "login" | "register";

export interface AccountAccessFormProps {
  providers?: { id: string; path?: string; label?: string }[];
  initialMode?: AuthMode;
  initialEmail?: string;
  notice?: React.ReactNode;
  onClearError?: () => void;
  loginMethod?: string;
  onLogin: (email: string, password: string) => Promise<void>;
  onRegister: (
    email: string,
    password: string,
    otpCode: string,
  ) => Promise<void>;
  onSendRegisterOtp: (
    email: string,
  ) => Promise<{ expiresInSeconds: number; resendCooldownSeconds: number }>;
  onOAuthLogin: (providerPath: string) => Promise<void>;
  mfaCode: string;
  setMfaCode: (value: string) => void;
  requiresMfa: boolean;
  loading: boolean;
  error: string | null;
}

export const AccountAccessForm: React.FC<AccountAccessFormProps> = ({
  providers = [],
  initialMode = "login",
  initialEmail = "",
  notice,
  onClearError,
  loginMethod = "all",
  onLogin,
  onRegister,
  onSendRegisterOtp,
  onOAuthLogin,
  mfaCode,
  setMfaCode,
  requiresMfa,
  loading,
  error,
}) => {
  const { t } = useTranslation();
  const [mode, setMode] = useState<AuthMode>(initialMode);

  // Shared fields
  const [email, setEmail] = useState(initialEmail);
  const [password, setPassword] = useState("");

  // Register-only fields
  const [registrationStep, setRegistrationStep] = useState<
    "details" | "verify"
  >("details");
  const [submitting, setSubmitting] = useState(false);
  const [confirmPassword, setConfirmPassword] = useState("");
  const [otpCode, setOtpCode] = useState("");
  const [sendingOtp, setSendingOtp] = useState(false);
  const [otpSentTo, setOtpSentTo] = useState<string | null>(null);
  const [otpCooldown, setOtpCooldown] = useState(0);
  const [otpExpiresIn, setOtpExpiresIn] = useState(300);
  const [oauthPending, setOauthPending] = useState(false);
  const busy = loading || sendingOtp || oauthPending || submitting;

  const verifying = mode === "register" && registrationStep === "verify";

  const [validationError, setValidationError] = useState<string | null>(null);

  useEffect(() => {
    setEmail(initialEmail);
  }, [initialEmail]);

  const isUserPassAllowed = loginMethod === "all" || loginMethod === "normal";

  useEffect(() => {
    if (otpCooldown <= 0) return;
    const timer = window.setInterval(() => {
      setOtpCooldown((prev) => (prev > 1 ? prev - 1 : 0));
    }, 1000);
    return () => window.clearInterval(timer);
  }, [otpCooldown]);

  const validateEmail = (value: string): string | null => {
    const trimmed = value.trim();
    if (!trimmed) {
      return t("auth.error.emptyEmail", "Vui lòng nhập địa chỉ email.");
    }
    if (!EMAIL_REGEX.test(trimmed)) {
      return t(
        "auth.error.invalidEmail",
        "Định dạng email không hợp lệ (ví dụ: ten@gmail.com).",
      );
    }
    return null;
  };

  const handleModeChange = (next: string) => {
    if (busy) return;
    setMode(next as AuthMode);
    setRegistrationStep("details");
    setOtpCode("");
    onClearError?.();
    setValidationError(null);
    setPassword("");
    setConfirmPassword("");
    setMfaCode("");
  };

  const handleLoginSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (busy) return;
    const emailError = validateEmail(email);
    if (emailError) {
      setValidationError(emailError);
      return;
    }
    if (!password) {
      setValidationError(
        t("auth.error.emptyPassword", "Vui lòng nhập mật khẩu."),
      );
      return;
    }
    if (requiresMfa && !mfaCode.trim()) {
      setValidationError(
        t("login.mfaRequired", "Vui lòng nhập mã xác thực 2 bước."),
      );
      return;
    }

    setValidationError(null);
    await onLogin(email.trim().toLowerCase(), password);
  };

  const handleSendOtp = async () => {
    if (busy) return;
    if (otpSentTo === email.trim().toLowerCase() && otpCooldown > 0) {
      setRegistrationStep("verify");
      return;
    }
    onClearError?.();
    const emailError = validateEmail(email);
    if (emailError) {
      setValidationError(emailError);
      return;
    }
    setValidationError(null);
    setSendingOtp(true);
    try {
      const normalized = email.trim().toLowerCase();
      const res = await onSendRegisterOtp(normalized);
      setOtpSentTo(normalized);
      setOtpCode("");
      setRegistrationStep("verify");
      setOtpExpiresIn(res.expiresInSeconds);
      setOtpCooldown(res.resendCooldownSeconds ?? 60);
    } catch (err) {
      setValidationError(
        err instanceof Error
          ? err.message
          : t(
              "auth.error.otpSendFailed",
              "Không thể gửi mã OTP. Vui lòng thử lại.",
            ),
      );
    } finally {
      setSendingOtp(false);
    }
  };

  const handleRegisterSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (busy) return;
    const emailError = validateEmail(email);
    if (emailError) {
      setValidationError(emailError);
      return;
    }
    if (password.length <= 6 || password.length > 72) {
      setValidationError(
        t("auth.error.shortPassword", "Mật khẩu phải dài từ 7 đến 72 ký tự."),
      );
      return;
    }
    if (password !== confirmPassword) {
      setValidationError(
        t("auth.error.passwordMismatch", "Mật khẩu xác nhận không khớp."),
      );
      return;
    }
    if (registrationStep === "details") {
      await handleSendOtp();
      return;
    }
    const cleanOtp = otpCode.trim();
    if (!/^\d{6}$/.test(cleanOtp)) {
      setValidationError(
        t("auth.error.invalidOtp", "Vui lòng nhập đúng mã OTP gồm 6 chữ số."),
      );
      return;
    }

    setValidationError(null);
    onClearError?.();
    setSubmitting(true);
    try {
      await onRegister(email.trim().toLowerCase(), password, cleanOtp);
    } catch (err) {
      setValidationError(
        err instanceof Error
          ? err.message
          : t(
              "auth.error.registerFailed",
              "Không thể xác nhận đăng ký. Vui lòng thử lại.",
            ),
      );
    } finally {
      setSubmitting(false);
    }
  };

  const handleOAuthLogin = async (providerPath: string) => {
    if (busy) return;
    setValidationError(null);
    onClearError?.();
    setOauthPending(true);
    try {
      await onOAuthLogin(providerPath);
    } catch (err) {
      setValidationError(
        err instanceof Error
          ? err.message
          : t(
              "auth.error.oauthFailed",
              "Không thể đăng nhập. Vui lòng thử lại.",
            ),
      );
    } finally {
      setOauthPending(false);
    }
  };

  const displayError = validationError || error;

  return (
    <Stack gap="lg" className="account-access" aria-busy={busy}>
      <div className="login-header">
        <div className="account-access__heading">
          <Logo variant="iconOnly" iconHeight="2rem" alt="HVH PDF" />
          <h1 className="login-title">
            {verifying
              ? t("auth.verifyEmailTitle", "Xác thực email")
              : mode === "login"
                ? t("auth.loginTitle", "Đăng nhập")
                : t("auth.registerTitle", "Đăng ký tài khoản")}
          </h1>
        </div>
        {isUserPassAllowed && verifying && (
          <p className="login-subtitle">
            {t(
              "auth.verifyEmailSubtitle",
              "Chỉ còn một bước để bắt đầu sử dụng HVH PDF.",
            )}
          </p>
        )}
      </div>

      {isUserPassAllowed && !verifying && (
        <SegmentedControl
          fullWidth
          radius="md"
          size="sm"
          value={mode}
          onChange={handleModeChange}
          disabled={busy}
          data={[
            { label: t("auth.tab.login", "Đăng nhập"), value: "login" },
            { label: t("auth.tab.register", "Đăng ký"), value: "register" },
          ]}
        />
      )}

      {displayError && (
        <div role="alert">
          <ErrorMessage error={displayError} />
        </div>
      )}

      {notice}
      {providers.length > 0 && !verifying && (
        <>
          <div className="account-access__providers">
            {providers.map((provider) => {
              const id = provider.id.split("/").pop() || provider.id;
              const label = provider.label || (id === "google" ? "Google" : id);
              const file = id === "azure" ? "microsoft.svg" : `${id}.svg`;
              return (
                <Button
                  key={provider.path || provider.id}
                  type="button"
                  variant="secondary"
                  className="account-access__provider"
                  disabled={busy}
                  leftSection={
                    <ProviderMark
                      file={file}
                      style={{ width: 20, height: 20, flexShrink: 0 }}
                    />
                  }
                  onClick={() =>
                    void handleOAuthLogin(provider.path || provider.id)
                  }
                >
                  {t("auth.continueWithProvider", {
                    defaultValue: "Tiếp tục với {{provider}}",
                    provider: label,
                  })}
                </Button>
              );
            })}
          </div>
          {oauthPending && (
            <p role="status" className="account-access__pending">
              {t(
                "setup.login.oauthPending",
                "Đang mở trình duyệt để đăng nhập…",
              )}
            </p>
          )}
          {isUserPassAllowed && (
            <div className="account-access__divider">
              <span>
                {t("auth.continueWithEmail", "Hoặc tiếp tục bằng email")}
              </span>
            </div>
          )}
        </>
      )}

      {isUserPassAllowed && mode === "login" && (
        <form onSubmit={(e) => void handleLoginSubmit(e)}>
          <fieldset disabled={busy} className="account-access__fields">
            <Stack gap="sm">
              <TextInput
                label={t("auth.email", "Email")}
                type="email"
                placeholder="ten@email.com"
                value={email}
                onChange={(e) => {
                  setEmail(e.currentTarget.value);
                  setValidationError(null);
                }}
                disabled={loading}
                required
                radius="md"
                autoComplete="email"
              />

              <PasswordInput
                label={t("auth.password", "Mật khẩu")}
                placeholder="Nhập mật khẩu của bạn"
                value={password}
                onChange={(e) => {
                  setPassword(e.currentTarget.value);
                  setValidationError(null);
                }}
                disabled={loading}
                required
                radius="md"
                autoComplete="current-password"
              />

              {(requiresMfa || Boolean(mfaCode)) && (
                <TextInput
                  label={t("auth.mfaCode", "Mã xác thực 2 bước (MFA)")}
                  placeholder="Nhập mã 6 số"
                  value={mfaCode}
                  onChange={(e) => {
                    setMfaCode(e.currentTarget.value);
                    setValidationError(null);
                  }}
                  disabled={loading}
                  required={requiresMfa}
                  radius="md"
                  autoComplete="one-time-code"
                  inputMode="numeric"
                />
              )}

              <Button
                type="submit"
                fullWidth
                size="md"
                disabled={loading}
                style={{ marginTop: "0.25rem" }}
              >
                {loading
                  ? t("auth.loggingIn", "Đang đăng nhập…")
                  : t("setup.login.submit", "Đăng nhập")}
              </Button>
            </Stack>
          </fieldset>
        </form>
      )}

      {isUserPassAllowed && mode === "register" && (
        <form onSubmit={(e) => void handleRegisterSubmit(e)}>
          <fieldset disabled={busy} className="account-access__fields">
            <Stack gap="md">
              {verifying ? (
                <>
                  <div className="account-access__verification" role="status">
                    <span
                      className="account-access__mail-icon"
                      aria-hidden="true"
                    >
                      <Icon name="mail" size={26} />
                    </span>
                    <p>{t("auth.otpSentTo", "Mã xác thực đã được gửi tới")}</p>
                    <strong>{otpSentTo}</strong>
                    <p>
                      {t("auth.otpExpiry", {
                        defaultValue:
                          "Nhập mã 6 chữ số trong email. Mã có hiệu lực {{minutes}} phút.",
                        minutes: Math.ceil(otpExpiresIn / 60),
                      })}
                    </p>
                  </div>
                  <TextInput
                    label={t("auth.otpCode", "Mã xác thực OTP")}
                    placeholder="000000"
                    className="account-access__otp-input"
                    inputMode="numeric"
                    autoComplete="one-time-code"
                    autoFocus
                    maxLength={6}
                    pattern="[0-9]{6}"
                    value={otpCode}
                    onChange={(e) => {
                      setOtpCode(
                        e.currentTarget.value.replace(/\D/g, "").slice(0, 6),
                      );
                      setValidationError(null);
                      onClearError?.();
                    }}
                    required
                    radius="md"
                  />
                  <Button
                    type="submit"
                    fullWidth
                    size="md"
                    disabled={busy}
                    loading={loading || submitting}
                  >
                    {loading || submitting
                      ? t("auth.verifying", "Đang xác nhận…")
                      : t("auth.confirmOtp", "Xác nhận")}
                  </Button>
                  <div className="account-access__verification-actions">
                    <p>{t("auth.didNotReceiveOtp", "Chưa nhận được mã?")}</p>
                    <Button
                      type="button"
                      variant="quiet"
                      disabled={busy || otpCooldown > 0}
                      onClick={() => void handleSendOtp()}
                    >
                      {sendingOtp
                        ? t("auth.sendingOtp", "Đang gửi mã…")
                        : otpCooldown > 0
                          ? t("auth.resendOtpCountdown", {
                              defaultValue: "Gửi lại mã sau {{seconds}}s",
                              seconds: otpCooldown,
                            })
                          : t("auth.resendOtp", "Gửi lại mã")}
                    </Button>
                    <Button
                      type="button"
                      variant="quiet"
                      disabled={busy}
                      leftSection={<Icon name="arrow-left" size={16} />}
                      onClick={() => {
                        setRegistrationStep("details");
                        setOtpCode("");
                        setValidationError(null);
                        onClearError?.();
                      }}
                    >
                      {t("auth.editRegistration", "Sửa thông tin đăng ký")}
                    </Button>
                  </div>
                </>
              ) : (
                <>
                  <TextInput
                    label={t("auth.email", "Email")}
                    type="email"
                    placeholder="ten@email.com"
                    value={email}
                    onChange={(e) => {
                      setEmail(e.currentTarget.value);
                      setOtpCode("");
                      setValidationError(null);
                    }}
                    required
                    radius="md"
                    autoComplete="email"
                  />
                  <PasswordInput
                    label={t("auth.password", "Mật khẩu")}
                    placeholder="Nhập mật khẩu của bạn"
                    maxLength={72}
                    value={password}
                    onChange={(e) => {
                      setPassword(e.currentTarget.value);
                      setValidationError(null);
                    }}
                    required
                    radius="md"
                    autoComplete="new-password"
                  />
                  <PasswordInput
                    label={t("auth.confirmPassword", "Xác nhận mật khẩu")}
                    placeholder="Nhập lại mật khẩu"
                    maxLength={72}
                    value={confirmPassword}
                    onChange={(e) => {
                      setConfirmPassword(e.currentTarget.value);
                      setValidationError(null);
                    }}
                    required
                    radius="md"
                    autoComplete="new-password"
                  />
                  <Button
                    type="submit"
                    fullWidth
                    size="md"
                    disabled={busy}
                    loading={sendingOtp}
                  >
                    {sendingOtp
                      ? t("auth.sendingOtp", "Đang gửi mã…")
                      : t("auth.createAccount", "Đăng ký")}
                  </Button>
                  <p className="account-access__registration-hint">
                    {t(
                      "auth.registrationOtpHint",
                      "Chúng tôi sẽ gửi mã xác thực đến email của bạn.",
                    )}
                  </p>
                </>
              )}
            </Stack>
          </fieldset>
        </form>
      )}
    </Stack>
  );
};
