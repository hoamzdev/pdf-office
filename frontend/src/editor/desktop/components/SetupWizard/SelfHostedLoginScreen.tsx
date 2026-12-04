import React, { useEffect, useState } from "react";
import { useTranslation } from "react-i18next";
import {
  Group,
  PasswordInput,
  SegmentedControl,
  Stack,
  Text,
  TextInput,
} from "@mantine/core";
import LoginHeader from "@editor/routes/login/LoginHeader";
import ErrorMessage from "@editor/auth/ui/ErrorMessage";
import DividerWithText from "@editor/components/shared/DividerWithText";
import { DesktopOAuthButtons } from "@editor/components/SetupWizard/DesktopOAuthButtons";
import { Button } from "@editor/ui/Button";
import { UserInfo } from "@editor/services/authService";
import { SSOProviderConfig } from "@editor/services/connectionModeService";
import "@editor/auth/ui/auth.css";
import { privateContentClassName } from "@editor/components/shared/privateContentClassName";
import { isServerLockedByBuild } from "@editor/config/lockedServer";

const EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

type AuthMode = "login" | "register";

interface SelfHostedLoginScreenProps {
  serverUrl: string;
  enabledOAuthProviders?: SSOProviderConfig[];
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
  onOAuthSuccess: (userInfo: UserInfo) => Promise<void>;
  mfaCode: string;
  setMfaCode: (value: string) => void;
  requiresMfa: boolean;
  loading: boolean;
  error: string | null;
}

export const SelfHostedLoginScreen: React.FC<SelfHostedLoginScreenProps> = ({
  serverUrl,
  enabledOAuthProviders,
  loginMethod = "all",
  onLogin,
  onRegister,
  onSendRegisterOtp,
  onOAuthSuccess,
  mfaCode,
  setMfaCode,
  requiresMfa,
  loading,
  error,
}) => {
  const { t } = useTranslation();
  const [mode, setMode] = useState<AuthMode>("login");

  // Shared fields
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");

  // Register-only fields
  const [confirmPassword, setConfirmPassword] = useState("");
  const [otpCode, setOtpCode] = useState("");
  const [sendingOtp, setSendingOtp] = useState(false);
  const [otpSentTo, setOtpSentTo] = useState<string | null>(null);
  const [otpCooldown, setOtpCooldown] = useState(0);

  const [validationError, setValidationError] = useState<string | null>(null);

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
    setMode(next as AuthMode);
    setValidationError(null);
  };

  const handleLoginSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const emailError = validateEmail(email);
    if (emailError) {
      setValidationError(emailError);
      return;
    }
    if (!password) {
      setValidationError(t("auth.error.emptyPassword", "Vui lòng nhập mật khẩu."));
      return;
    }
    if (password.length <= 6) {
      setValidationError(
        t(
          "auth.error.shortPassword",
          "Mật khẩu phải có nhiều hơn 6 ký tự (tối thiểu 7 ký tự).",
        ),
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
      setOtpCooldown(res.resendCooldownSeconds || 60);
    } catch (err) {
      setValidationError(
        err instanceof Error
          ? err.message
          : t("auth.error.otpSendFailed", "Không thể gửi mã OTP. Vui lòng thử lại."),
      );
    } finally {
      setSendingOtp(false);
    }
  };

  const handleRegisterSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const emailError = validateEmail(email);
    if (emailError) {
      setValidationError(emailError);
      return;
    }
    if (password.length <= 6) {
      setValidationError(
        t(
          "auth.error.shortPassword",
          "Mật khẩu phải có nhiều hơn 6 ký tự (tối thiểu 7 ký tự).",
        ),
      );
      return;
    }
    if (password !== confirmPassword) {
      setValidationError(
        t("auth.error.passwordMismatch", "Mật khẩu xác nhận không khớp."),
      );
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
    await onRegister(email.trim().toLowerCase(), password, cleanOtp);
  };

  const handleOAuthError = (errorMessage: string) => {
    setValidationError(errorMessage);
  };

  const displayError = validationError || error;

  return (
    <Stack gap="md">
      <LoginHeader
        title={
          mode === "login"
            ? t("setup.selfhosted.title", "Đăng nhập HVH PDF")
            : t("setup.selfhosted.registerTitle", "Tạo tài khoản HVH PDF")
        }
        subtitle={
          isUserPassAllowed
            ? mode === "login"
              ? t(
                  "setup.selfhosted.subtitle",
                  "Đăng nhập bằng email hoặc tài khoản Google của bạn",
                )
              : t(
                  "setup.selfhosted.registerSubtitle",
                  "Xác thực email bằng mã OTP để bắt đầu sử dụng",
                )
            : undefined
        }
      />

      {isUserPassAllowed && (
        <SegmentedControl
          fullWidth
          radius="md"
          size="sm"
          value={mode}
          onChange={handleModeChange}
          disabled={loading || sendingOtp}
          data={[
            { label: t("auth.tab.login", "Đăng nhập"), value: "login" },
            { label: t("auth.tab.register", "Đăng ký"), value: "register" },
          ]}
        />
      )}

      <ErrorMessage error={displayError} />

      {mode === "register" && otpSentTo && (
        <div
          role="status"
          style={{
            padding: "0.65rem 0.85rem",
            borderRadius: "8px",
            border:
              "1px solid color-mix(in srgb, var(--mantine-color-green-6) 35%, transparent)",
            background:
              "color-mix(in srgb, var(--mantine-color-green-6) 10%, transparent)",
            fontSize: "0.85rem",
            lineHeight: 1.45,
          }}
        >
          Đã gửi mã OTP 6 số tới <strong>{otpSentTo}</strong>. Kiểm tra hộp thư
          đến (hoặc thư mục Spam) — mã có hiệu lực 5 phút.
        </div>
      )}

      {!isServerLockedByBuild() && (
        <Text size="xs" c="dimmed" ta="center">
          {t("setup.login.connectingTo", "Máy chủ:")}{" "}
          <Text span fw={500} className={privateContentClassName}>
            {serverUrl}
          </Text>
        </Text>
      )}

      {isUserPassAllowed && mode === "login" && (
        <form onSubmit={(e) => void handleLoginSubmit(e)}>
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
              placeholder="Nhập mật khẩu (> 6 ký tự)"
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
        </form>
      )}

      {isUserPassAllowed && mode === "register" && (
        <form onSubmit={(e) => void handleRegisterSubmit(e)}>
          <Stack gap="sm">
            <div>
              <Group align="flex-end" gap="xs" wrap="nowrap">
                <TextInput
                  label={t("auth.email", "Email")}
                  type="email"
                  placeholder="ten@email.com"
                  value={email}
                  onChange={(e) => {
                    setEmail(e.currentTarget.value);
                    setValidationError(null);
                  }}
                  disabled={loading || sendingOtp}
                  required
                  radius="md"
                  autoComplete="email"
                  style={{ flex: 1 }}
                />
                <Button
                  type="button"
                  variant="secondary"
                  size="sm"
                  disabled={loading || sendingOtp || otpCooldown > 0}
                  onClick={() => void handleSendOtp()}
                  style={{ height: 36, whiteSpace: "nowrap" }}
                >
                  {sendingOtp
                    ? "Đang gửi…"
                    : otpCooldown > 0
                      ? `Gửi lại (${otpCooldown}s)`
                      : otpSentTo
                        ? "Gửi lại OTP"
                        : "Gửi mã OTP"}
                </Button>
              </Group>
            </div>

            <TextInput
              label={t("auth.otpCode", "Mã xác thực OTP")}
              placeholder="Nhập 6 chữ số từ email"
              inputMode="numeric"
              maxLength={6}
              value={otpCode}
              onChange={(e) => {
                setOtpCode(e.currentTarget.value.replace(/\D/g, "").slice(0, 6));
                setValidationError(null);
              }}
              disabled={loading}
              required
              radius="md"
              styles={{
                input: {
                  letterSpacing: "0.25em",
                  fontWeight: 600,
                },
              }}
            />

            <PasswordInput
              label={t("auth.password", "Mật khẩu")}
              placeholder="Ít nhất 7 ký tự (> 6 ký tự)"
              description={t(
                "auth.passwordHint",
                "Mật khẩu phải dài hơn 6 ký tự.",
              )}
              value={password}
              onChange={(e) => {
                setPassword(e.currentTarget.value);
                setValidationError(null);
              }}
              disabled={loading}
              required
              radius="md"
              autoComplete="new-password"
            />

            <PasswordInput
              label={t("auth.confirmPassword", "Xác nhận mật khẩu")}
              placeholder="Nhập lại mật khẩu"
              value={confirmPassword}
              onChange={(e) => {
                setConfirmPassword(e.currentTarget.value);
                setValidationError(null);
              }}
              disabled={loading}
              required
              radius="md"
              autoComplete="new-password"
            />

            <Button
              type="submit"
              fullWidth
              size="md"
              disabled={loading || sendingOtp}
              style={{ marginTop: "0.25rem" }}
            >
              {loading
                ? t("auth.registering", "Đang tạo tài khoản…")
                : t("auth.registerSubmit", "Đăng ký tài khoản")}
            </Button>
          </Stack>
        </form>
      )}

      {enabledOAuthProviders && enabledOAuthProviders.length > 0 && (
        <>
          {isUserPassAllowed && (
            <DividerWithText
              text={t("setup.login.orContinueWith", "Hoặc tiếp tục với")}
              respondsToDarkMode={false}
              opacity={0.45}
            />
          )}

          <DesktopOAuthButtons
            onOAuthSuccess={onOAuthSuccess}
            onError={handleOAuthError}
            isDisabled={loading || sendingOtp}
            serverUrl={serverUrl}
            providers={enabledOAuthProviders}
          />
        </>
      )}
    </Stack>
  );
};
