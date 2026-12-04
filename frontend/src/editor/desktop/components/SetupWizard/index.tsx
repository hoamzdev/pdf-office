import React, { useCallback, useEffect, useState } from "react";
import { useTranslation } from "react-i18next";
import { Stack, Text, Alert, Loader, Center } from "@mantine/core";
import { Button } from "@editor/ui/Button";
import { DesktopAuthLayout } from "@editor/components/SetupWizard/DesktopAuthLayout";
import { ServerSelectionScreen } from "@editor/components/SetupWizard/ServerSelectionScreen";
import { SelfHostedLoginScreen } from "@editor/components/SetupWizard/SelfHostedLoginScreen";
import {
  ServerConfig,
  SSOProviderConfig,
  connectionModeService,
} from "@editor/services/connectionModeService";
import {
  AuthServiceError,
  authService,
  UserInfo,
} from "@editor/services/authService";
import { tauriBackendService } from "@editor/services/tauriBackendService";
import { isTauri } from "@tauri-apps/api/core";
import { fetch as tauriFetch } from "@tauri-apps/plugin-http";
import { listen } from "@tauri-apps/api/event";
import "@editor/auth/ui/auth.css";
import { DisabledButtonWithTooltip } from "@editor/components/shared/DisabledButtonWithTooltip";
import { isServerLockedByBuild } from "@editor/config/lockedServer";
import AuthPresentation from "@editor/auth/ui/AuthPresentation";

const getDefaultBackendUrl = (): string =>
  (import.meta.env.VITE_DESKTOP_BACKEND_URL || "").trim().replace(/\/+$/, "");

const desktopFetch = (input: string) =>
  isTauri() ? tauriFetch(input) : fetch(input);

enum SetupStep {
  ServerSelection,
  SelfHostedLogin,
}

interface SetupWizardProps {
  onComplete: () => void;
  selfHostedOnly?: boolean;
  /** Omit the DesktopAuthLayout wrapper — use when rendering inside a modal */
  noLayout?: boolean;
  /** Called when the user dismisses the wizard (modal close button) */
  onClose?: () => void;
}

export const SetupWizard: React.FC<SetupWizardProps> = ({
  onComplete,
  selfHostedOnly = true,
  noLayout = false,
}) => {
  const { t } = useTranslation();
  const [activeStep, setActiveStep] = useState(SetupStep.ServerSelection);
  const [serverConfig, setServerConfig] = useState<ServerConfig | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [selfHostedMfaCode, setSelfHostedMfaCode] = useState("");
  const [selfHostedMfaRequired, setSelfHostedMfaRequired] = useState(false);
  const [lockConnectionMode, setLockConnectionMode] = useState(false);
  const [requireSignIn, setRequireSignIn] = useState(false);
  const [policyLoaded, setPolicyLoaded] = useState(false);
  const [policyError, setPolicyError] = useState(false);
  const [lockedServerUnreachable, setLockedServerUnreachable] = useState(false);
  const [lockedServerChecking, setLockedServerChecking] = useState(false);

  const handleLocalMode = async () => {
    try {
      setLoading(true);
      setError(null);
      // Save the server URL so it pre-fills on reconnect
      if (serverConfig?.url) {
        localStorage.setItem("server_url", serverConfig.url);
      }
      await connectionModeService.switchToLocal();
      tauriBackendService.startBackend().catch(console.error);
      onComplete();
    } catch (err) {
      console.error("Failed to continue in local mode:", err);
      setError(err instanceof Error ? err.message : String(err));
      setLoading(false);
    }
  };

  const handleSelfHostedSkipLogin = async (config: ServerConfig) => {
    try {
      setLoading(true);
      setError(null);
      await connectionModeService.switchToSelfHosted(config);
      onComplete();
    } catch (err) {
      console.error("[SetupWizard] Failed to connect without login:", err);
      setError(err instanceof Error ? err.message : String(err));
      setLoading(false);
    }
  };

  const handleServerSelection = (config: ServerConfig) => {
    console.log("[SetupWizard] Server selected:", config);
    console.log("[SetupWizard] OAuth providers:", config.enabledOAuthProviders);
    console.log("[SetupWizard] Login method:", config.loginMethod);
    setServerConfig(config);
    setError(null);
    setSelfHostedMfaCode("");
    setSelfHostedMfaRequired(false);
    if (config.loginEnabled === false) {
      void handleSelfHostedSkipLogin(config);
      return;
    }
    setActiveStep(SetupStep.SelfHostedLogin);
  };

  const handleSendRegisterOtp = async (email: string) => {
    if (!serverConfig) {
      throw new Error(t("setup.error.noServer", "Chưa cấu hình máy chủ."));
    }
    return authService.sendRegistrationOtp(serverConfig.url, email);
  };

  const handleSelfHostedRegister = async (
    email: string,
    password: string,
    otpCode: string,
  ) => {
    if (!serverConfig) {
      setError(t("setup.error.noServer", "Chưa cấu hình máy chủ."));
      return;
    }

    try {
      setLoading(true);
      setError(null);
      await authService.register(serverConfig.url, email, password, otpCode);
      await connectionModeService.switchToSelfHosted(serverConfig);
      onComplete();
    } catch (err) {
      console.error("[SetupWizard] Self-hosted registration failed:", err);
      const message =
        err instanceof Error
          ? err.message
          : typeof err === "string"
            ? err
            : t("setup.error.registerFailed", "Đăng ký thất bại.");
      setError(message);
    } finally {
      setLoading(false);
    }
  };

  const handleSelfHostedLogin = async (username: string, password: string) => {
    console.log("[SetupWizard] 🔐 Starting self-hosted login");
    console.log(`[SetupWizard] Server: ${serverConfig?.url}`);
    console.log(`[SetupWizard] Username: ${username}`);

    if (!serverConfig) {
      console.error("[SetupWizard] ❌ No server configured");
      setError(t("setup.error.noServer", "No server configured"));
      return;
    }

    try {
      setLoading(true);
      setError(null);

      console.log("[SetupWizard] Step 1: Authenticating with server...");
      const trimmedMfa = selfHostedMfaCode.trim();
      const mfaCode = trimmedMfa ? trimmedMfa : undefined;
      await authService.login(serverConfig.url, username, password, mfaCode);
      console.log("[SetupWizard] ✅ Authentication successful");

      setSelfHostedMfaRequired(false);
      setSelfHostedMfaCode("");

      console.log("[SetupWizard] Step 2: Switching to self-hosted mode...");
      await connectionModeService.switchToSelfHosted(serverConfig);
      console.log("[SetupWizard] ✅ Switched to self-hosted mode");

      console.log("[SetupWizard] ✅ Setup complete, calling onComplete()");
      onComplete();
    } catch (err) {
      console.error("[SetupWizard] ❌ Self-hosted login failed:", err);
      let errorMessage = t(
        "setup.error.selfHostedLoginFailed",
        "Self-hosted login failed",
      );
      if (err instanceof AuthServiceError) {
        if (err.code === "mfa_required" || err.code === "invalid_mfa_code") {
          setSelfHostedMfaRequired(true);
        }
        errorMessage = err.message;
      } else if (err instanceof Error) {
        errorMessage = err.message;
      } else if (typeof err === "string") {
        errorMessage = err;
      }
      if (
        errorMessage.toLowerCase().includes("mfa_required") ||
        errorMessage.toLowerCase().includes("invalid_mfa_code")
      ) {
        setSelfHostedMfaRequired(true);
      }
      console.error("[SetupWizard] Error message:", errorMessage);
      setError(errorMessage);
      setLoading(false);
    }
  };

  const handleSelfHostedOAuthSuccess = async (_userInfo: UserInfo) => {
    console.log("[SetupWizard] 🔐 OAuth login successful, completing setup");
    console.log(`[SetupWizard] Server: ${serverConfig?.url}`);

    if (!serverConfig) {
      console.error("[SetupWizard] ❌ No server configured");
      setError(t("setup.error.noServer", "No server configured"));
      return;
    }

    try {
      setLoading(true);
      setError(null);

      console.log("[SetupWizard] Step 1: OAuth already completed");
      console.log("[SetupWizard] Step 2: Switching to self-hosted mode...");
      await connectionModeService.switchToSelfHosted(serverConfig);
      console.log("[SetupWizard] ✅ Switched to self-hosted mode");

      console.log("[SetupWizard] ✅ Setup complete, calling onComplete()");
      onComplete();
    } catch (err) {
      console.error(
        "[SetupWizard] ❌ Self-hosted OAuth login completion failed:",
        err,
      );
      const errorMessage =
        err instanceof Error
          ? err.message
          : t("setup.error.loginIncomplete", "Failed to complete login");
      console.error("[SetupWizard] Error message:", errorMessage);
      setError(errorMessage);
      setLoading(false);
    }
  };

  useEffect(() => {
    const unsubscribePromise = listen<string>("deep-link", async (event) => {
      const url = event.payload;
      if (!url) return;

      try {
        const parsed = new URL(url);

        const hash = parsed.hash.replace(/^#/, "");
        const params = new URLSearchParams(hash);
        const type = params.get("type") || parsed.searchParams.get("type");
        // Self-hosted SSO deep links are normally handled by authService.loginWithSelfHostedOAuth.
        // Fallback here only if no in-flight auth listener exists (e.g. renderer reload mid-flow).
        if (type === "sso" || type === "sso-selfhosted") {
          if (authService.isSelfHostedDeepLinkFlowActive()) {
            return;
          }

          const code = params.get("code");
          const nonce = params.get("nonce");
          const serverFromQuery = parsed.searchParams.get("server");
          const serverUrl = serverFromQuery || serverConfig?.url;
          if (!code || !nonce || !serverUrl) {
            console.error(
              "[SetupWizard] Deep link missing code, nonce, or server for SSO completion",
            );
            return;
          }

          setLoading(true);
          setError(null);

          await authService.completeSelfHostedOAuthCallback(
            serverUrl,
            code,
            nonce,
          );
          await connectionModeService.switchToSelfHosted({ url: serverUrl });
          onComplete();
          return;
        }
      } catch (err) {
        console.error("[SetupWizard] Failed to handle deep link", err);
        setError(
          err instanceof Error
            ? err.message
            : t("setup.error.signupIncomplete", "Failed to complete signup"),
        );
        setLoading(false);
      }
    });

    return () => {
      void unsubscribePromise.then((unsub) => unsub());
    };
  }, [onComplete, serverConfig?.url]);

  const handleBack = () => {
    if (lockConnectionMode) {
      return;
    }
    setError(null);
    if (activeStep === SetupStep.SelfHostedLogin) {
      setSelfHostedMfaCode("");
      setSelfHostedMfaRequired(false);
      setActiveStep(SetupStep.ServerSelection);
    }
  };

  const loadLockedConfig = useCallback(async () => {
    setPolicyError(false);
    const currentConfig = await connectionModeService
      .getCurrentConfig()
      .catch(() => null);
    if (!currentConfig) {
      setPolicyError(true);
      return;
    }
    setRequireSignIn(currentConfig.require_sign_in ?? false);
    setPolicyLoaded(true);
    const isLocked = Boolean(currentConfig.lock_connection_mode);
    const configuredUrl =
      currentConfig.server_config?.url ||
      (selfHostedOnly ? getDefaultBackendUrl() : "");
    if (!isLocked && (!selfHostedOnly || !configuredUrl)) return;
    if (!configuredUrl) return;

    setLockConnectionMode(isLocked);
    setLockedServerUnreachable(false);
    setLockedServerChecking(true);

    const savedUrl = configuredUrl.replace(/\/+$/, "");
    let updatedConfig: ServerConfig = {
      ...(currentConfig.server_config ?? { url: savedUrl }),
    };

    try {
      const response = await desktopFetch(
        `${savedUrl}/api/v1/proprietary/ui-data/login`,
      );

      if (response.ok) {
        const data = await response.json();
        const enabledProviders: SSOProviderConfig[] = [];
        const providerEntries = Object.entries(data.providerList || {});

        providerEntries.forEach(([path, label]) => {
          const id = path.split("/").pop();
          if (id) {
            enabledProviders.push({
              id,
              path,
              label: typeof label === "string" ? label : undefined,
            });
          }
        });

        updatedConfig = {
          ...updatedConfig,
          enabledOAuthProviders:
            enabledProviders.length > 0 ? enabledProviders : undefined,
          loginMethod: data.loginMethod || "all",
        };

        setServerConfig(updatedConfig);
        setLockedServerChecking(false);
        setActiveStep(SetupStep.SelfHostedLogin);
      } else {
        // Server responded but with an error — still show login form
        updatedConfig = { ...updatedConfig, loginMethod: "all" };
        setServerConfig(updatedConfig);
        setLockedServerChecking(false);
        setActiveStep(SetupStep.SelfHostedLogin);
      }
    } catch (err) {
      // Network error — server is unreachable
      console.error("[SetupWizard] Server unreachable:", err);
      setServerConfig(updatedConfig);
      setLockedServerChecking(false);
      setLockedServerUnreachable(true);
      setActiveStep(SetupStep.SelfHostedLogin);
    }
  }, [selfHostedOnly]);

  useEffect(() => {
    void loadLockedConfig();
  }, [loadLockedConfig]);

  if (policyError)
    return (
      <Center py="xl">
        <Stack>
          <Text>
            {t(
              "setup.error.policyUnavailable",
              "Unable to load your organisation's sign-in settings.",
            )}
          </Text>
          <Button onClick={() => void loadLockedConfig()}>
            {t("common.retry", "Retry")}
          </Button>
        </Stack>
      </Center>
    );

  if (!policyLoaded)
    return (
      <Center py="xl">
        <Loader />
      </Center>
    );

  const wizardContent = (
    <>
      {/* Step Content */}
      {!lockConnectionMode &&
        !lockedServerChecking &&
        activeStep === SetupStep.ServerSelection && (
          <ServerSelectionScreen
            onSelect={handleServerSelection}
            loading={loading}
            error={error}
          />
        )}

      {lockedServerChecking && (
        <Center py="xl">
          <Loader size="md" />
        </Center>
      )}

      {activeStep === SetupStep.SelfHostedLogin &&
        lockedServerUnreachable &&
        !lockedServerChecking && (
          <Stack gap="md" style={{ padding: "0.5rem 0" }}>
            <Alert
              color="orange"
              title={t(
                "setup.selfhosted.unreachable.title",
                "Cannot connect to server",
              )}
            >
              <Text size="sm">
                {isServerLockedByBuild()
                  ? t(
                      "setup.selfhosted.unreachable.messageHidden",
                      "Could not reach the server. Check your connection and try again.",
                    )
                  : t(
                      "setup.selfhosted.unreachable.message",
                      "Could not reach {{url}}. Check that the server is running and accessible.",
                      {
                        url: serverConfig?.url,
                      },
                    )}
              </Text>
            </Alert>
            <Button
              fullWidth
              loading={loading}
              onClick={() => void loadLockedConfig()}
            >
              {t("setup.selfhosted.unreachable.retry", "Retry")}
            </Button>
            {isServerLockedByBuild() ? null : lockConnectionMode ? (
              <DisabledButtonWithTooltip
                tooltip={t(
                  "setup.selfhosted.changeServerLocked",
                  "Your organisation has restricted this app to a specific server",
                )}
              >
                {t(
                  "setup.selfhosted.unreachable.changeServer",
                  "Connect to a different server",
                )}
              </DisabledButtonWithTooltip>
            ) : (
              <Button
                variant="secondary"
                fullWidth
                loading={loading}
                onClick={() => {
                  setLockedServerUnreachable(false);
                  setActiveStep(SetupStep.ServerSelection);
                }}
              >
                {t(
                  "setup.selfhosted.unreachable.changeServer",
                  "Connect to a different server",
                )}
              </Button>
            )}
            {!requireSignIn && !isServerLockedByBuild() && (
              <Button
                variant="tertiary"
                accent="neutral"
                fullWidth
                onClick={handleLocalMode}
              >
                {t(
                  "setup.selfhosted.unreachable.continueOffline",
                  "Use local tools instead",
                )}
              </Button>
            )}
          </Stack>
        )}

      {activeStep === SetupStep.SelfHostedLogin &&
        !lockedServerUnreachable &&
        !lockedServerChecking && (
          <>
            <SelfHostedLoginScreen
              serverUrl={serverConfig?.url || ""}
              enabledOAuthProviders={serverConfig?.enabledOAuthProviders}
              onClearError={() => setError(null)}
              loginMethod={serverConfig?.loginMethod}
              onLogin={handleSelfHostedLogin}
              onRegister={handleSelfHostedRegister}
              onSendRegisterOtp={handleSendRegisterOtp}
              onOAuthSuccess={handleSelfHostedOAuthSuccess}
              mfaCode={selfHostedMfaCode}
              setMfaCode={setSelfHostedMfaCode}
              requiresMfa={selfHostedMfaRequired}
              loading={loading}
              error={error}
            />
            {!requireSignIn && !isServerLockedByBuild() && (
              <div
                className="navigation-link-container"
                style={{
                  marginTop: "1.5rem",
                  display: "flex",
                  flexDirection: "column",
                  gap: "0.5rem",
                  alignItems: "center",
                }}
              >
                {serverConfig && (
                  <Button
                    variant="secondary"
                    onClick={() => void handleSelfHostedSkipLogin(serverConfig)}
                    disabled={loading}
                  >
                    {t(
                      "setup.selfhosted.continueWithoutSignIn",
                      "Continue without signing in",
                    )}
                  </Button>
                )}
                <Button
                  variant="tertiary"
                  onClick={handleLocalMode}
                  className="navigation-link-button"
                  disabled={loading}
                >
                  {t(
                    "setup.selfhosted.switchToLocal",
                    "Use local tools instead",
                  )}
                </Button>
              </div>
            )}
          </>
        )}

      {/* Back Button */}
      {!lockConnectionMode &&
        activeStep > SetupStep.ServerSelection &&
        !loading && (
          <div
            className="navigation-link-container"
            style={{ marginTop: "1.5rem" }}
          >
            <Button
              variant="tertiary"
              onClick={handleBack}
              className="navigation-link-button"
            >
              {t("common.back", "Back")}
            </Button>
          </div>
        )}
    </>
  );

  if (noLayout) {
    return <AuthPresentation>{wizardContent}</AuthPresentation>;
  }

  return <DesktopAuthLayout>{wizardContent}</DesktopAuthLayout>;
};
