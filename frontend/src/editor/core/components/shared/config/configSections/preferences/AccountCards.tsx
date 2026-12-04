import React, { useCallback, useMemo, useState } from "react";
import { Icon } from "@editor/ui/Icon";
import { SettingsCard } from "@editor/components/shared/config/SettingsCard";
import {
  Alert,
  Group,
  Modal,
  Paper,
  PasswordInput,
  Stack,
  Text,
  TextInput,
} from "@mantine/core";
import { Button } from "@editor/ui/Button";
import { useTranslation } from "react-i18next";
import { alert as showToast } from "@editor/components/toast";
import { useAuth } from "@editor/auth/UseSession";
import { accountService } from "@editor/services/accountService";
import { Z_INDEX_OVER_CONFIG_MODAL } from "@editor/styles/zIndex";
import { useAccountLogout } from "@editor/extensions/accountLogout";
import { withBasePath } from "@editor/constants/app";
import { privateContentClassName } from "@editor/components/shared/privateContentClassName";

/** The signed-in user's shape is layer-specific, so read fields defensively. */
function userField(source: unknown, key: string): string | undefined {
  if (!source || typeof source !== "object") return undefined;
  const value = (source as Record<string, unknown>)[key];
  return typeof value === "string" ? value : undefined;
}

/**
 * The Account card of the Preferences page (password change, username change, logout).
 * MFA is omitted because the local pdf_tools backend does not implement MFA.
 */
export function AccountCards() {
  const { t } = useTranslation();
  const { user, signOut } = useAuth();
  const accountLogout = useAccountLogout();
  const [passwordModalOpen, setPasswordModalOpen] = useState(false);
  const [usernameModalOpen, setUsernameModalOpen] = useState(false);

  const [currentPassword, setCurrentPassword] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [passwordError, setPasswordError] = useState("");
  const [passwordSubmitting, setPasswordSubmitting] = useState(false);

  const [currentPasswordForUsername, setCurrentPasswordForUsername] =
    useState("");
  const [newUsername, setNewUsername] = useState("");
  const [usernameError, setUsernameError] = useState("");
  const [usernameSubmitting, setUsernameSubmitting] = useState(false);

  const authTypeFromMetadata = useMemo(() => {
    const metadata = (user as { app_metadata?: unknown } | null)?.app_metadata;
    const explicit = userField(metadata, "authenticationType");
    return explicit ?? userField(metadata, "authType");
  }, [user]);

  const normalizedAuthType = useMemo(() => {
    const raw = userField(user, "authenticationType") ?? authTypeFromMetadata;
    return (raw ?? "").toLowerCase();
  }, [authTypeFromMetadata, user]);
  const isSsoUser = useMemo(
    () => ["sso", "oauth2", "saml2"].includes(normalizedAuthType),
    [normalizedAuthType],
  );

  const userIdentifier = useMemo(() => {
    const displayName = userField(user, "displayName");
    const email = userField(user, "email");
    const username = userField(user, "username");
    const safeUsername =
      username && !/^google_[0-9a-f]{32}$/i.test(username) ? username : undefined;
    if (displayName && email && displayName !== email) {
      return `${displayName} (${email})`;
    }
    return displayName || email || safeUsername || username || "";
  }, [user]);

  const redirectToLogin = useCallback(() => {
    window.location.assign(withBasePath("/login"));
  }, []);

  const handleLogout = useCallback(async () => {
    await accountLogout({ signOut, redirectToLogin });
  }, [accountLogout, redirectToLogin, signOut]);

  if (!user) {
    return (
      <SettingsCard
        id="account"
        title={t("account.accountSettings", "Account")}
        description={t("account.notSignedIn", "Not signed in")}
      >
        <Paper withBorder p="md" radius="md">
          <Group justify="space-between" align="center" wrap="wrap" gap="sm">
            <Text size="sm" c="dimmed">
              {t(
                "account.guestDescription",
                "You are using the app without an account.",
              )}
            </Text>
            <Button
              leftSection={<Icon name="log-in" />}
              onClick={redirectToLogin}
            >
              {t("login.title", "Sign in")}
            </Button>
          </Group>
        </Paper>
      </SettingsCard>
    );
  }

  const handlePasswordSubmit = async (event: React.FormEvent) => {
    event.preventDefault();

    if (isSsoUser) {
      setPasswordError(
        t(
          "settings.security.password.ssoDisabled",
          "Password changes are managed by your identity provider.",
        ),
      );
      return;
    }

    if (!currentPassword || !newPassword || !confirmPassword) {
      setPasswordError(
        t("settings.security.password.required", "All fields are required."),
      );
      return;
    }

    if (newPassword !== confirmPassword) {
      setPasswordError(
        t("settings.security.password.mismatch", "New passwords do not match."),
      );
      return;
    }

    try {
      setPasswordSubmitting(true);
      setPasswordError("");

      await accountService.changePassword(currentPassword, newPassword);

      showToast({
        alertType: "success",
        title: t(
          "settings.security.password.success",
          "Password updated successfully. Please sign in again.",
        ),
      });

      setCurrentPassword("");
      setNewPassword("");
      setConfirmPassword("");
      setPasswordModalOpen(false);
      await handleLogout();
    } catch (err) {
      const axiosError = err as { response?: { data?: { message?: string } } };
      setPasswordError(
        axiosError.response?.data?.message ||
          t(
            "settings.security.password.error",
            "Unable to update password. Please verify your current password and try again.",
          ),
      );
    } finally {
      setPasswordSubmitting(false);
    }
  };

  const handleUsernameSubmit = async (event: React.FormEvent) => {
    event.preventDefault();

    if (isSsoUser) {
      setUsernameError(
        t(
          "changeCreds.ssoManaged",
          "Your account is managed by your identity provider.",
        ),
      );
      return;
    }

    if (!currentPasswordForUsername || !newUsername) {
      setUsernameError(
        t("settings.security.password.required", "All fields are required."),
      );
      return;
    }

    try {
      setUsernameSubmitting(true);
      setUsernameError("");

      await accountService.changeUsername(
        newUsername,
        currentPasswordForUsername,
      );

      showToast({
        alertType: "success",
        title: t("changeCreds.credsUpdated", "Account updated"),
        body: t(
          "changeCreds.description",
          "Changes saved. Please log in again.",
        ),
      });

      setNewUsername("");
      setCurrentPasswordForUsername("");
      setUsernameModalOpen(false);
      await handleLogout();
    } catch (err) {
      const axiosError = err as { response?: { data?: { message?: string } } };
      setUsernameError(
        axiosError.response?.data?.message ||
          t(
            "changeCreds.error",
            "Unable to update username. Please verify your password and try again.",
          ),
      );
    } finally {
      setUsernameSubmitting(false);
    }
  };

  return (
    <>
      <SettingsCard
        id="account"
        title={t("account.accountSettings", "Account")}
        description={t("changeCreds.header", "Update Your Account Details")}
      >
        <Paper withBorder p="md" radius="md">
          <Stack gap="sm">
            <Text
              size="sm"
              c="dimmed"
              className={userIdentifier ? privateContentClassName : undefined}
            >
              {userIdentifier
                ? t("settings.general.user", "User") + ": " + userIdentifier
                : t("account.accountSettings", "Account Settings")}
            </Text>

            <Stack gap="xs">
              {isSsoUser && (
                <Alert
                  icon={<Icon name="info" size="1rem" />}
                  color="blue"
                  variant="light"
                >
                  {t(
                    "changeCreds.ssoManaged",
                    "Your account is managed by your identity provider.",
                  )}
                </Alert>
              )}

              <Group gap="sm" wrap="wrap">
                {!isSsoUser && (
                  <Button
                    leftSection={<Icon name="key" />}
                    onClick={() => setPasswordModalOpen(true)}
                  >
                    {t("settings.security.password.update", "Update password")}
                  </Button>
                )}

                {!isSsoUser && (
                  <Button
                    variant="secondary"
                    leftSection={<Icon name="pencil" />}
                    onClick={() => setUsernameModalOpen(true)}
                  >
                    {t("account.changeUsername", "Change username")}
                  </Button>
                )}

                <Button
                  variant="secondary"
                  accent="danger"
                  leftSection={<Icon name="log-out" />}
                  onClick={handleLogout}
                >
                  {t("settings.general.logout", "Log out")}
                </Button>
              </Group>
            </Stack>
          </Stack>
        </Paper>
      </SettingsCard>

      <Modal
        opened={passwordModalOpen}
        onClose={() => setPasswordModalOpen(false)}
        title={t("settings.security.title", "Change password")}
        withinPortal
        zIndex={Z_INDEX_OVER_CONFIG_MODAL}
      >
        <form onSubmit={handlePasswordSubmit}>
          <Stack gap="md">
            <Text size="sm" c="dimmed">
              {t(
                "settings.security.password.subtitle",
                "Change your password. You will be logged out after updating.",
              )}
            </Text>

            {passwordError && (
              <Alert
                icon={<Icon name="circle-alert" size="1rem" />}
                color="red"
                variant="light"
              >
                {passwordError}
              </Alert>
            )}

            <PasswordInput
              className={privateContentClassName}
              label={t(
                "settings.security.password.current",
                "Current password",
              )}
              placeholder={t(
                "settings.security.password.currentPlaceholder",
                "Enter your current password",
              )}
              value={currentPassword}
              onChange={(event) =>
                setCurrentPassword(event.currentTarget.value)
              }
              required
            />

            <PasswordInput
              className={privateContentClassName}
              label={t("settings.security.password.new", "New password")}
              placeholder={t(
                "settings.security.password.newPlaceholder",
                "Enter a new password",
              )}
              value={newPassword}
              onChange={(event) => setNewPassword(event.currentTarget.value)}
              required
            />

            <PasswordInput
              className={privateContentClassName}
              label={t(
                "settings.security.password.confirm",
                "Confirm new password",
              )}
              placeholder={t(
                "settings.security.password.confirmPlaceholder",
                "Re-enter your new password",
              )}
              value={confirmPassword}
              onChange={(event) =>
                setConfirmPassword(event.currentTarget.value)
              }
              required
            />

            <Group justify="flex-end" gap="sm">
              <Button
                variant="secondary"
                onClick={() => setPasswordModalOpen(false)}
              >
                {t("common.cancel", "Cancel")}
              </Button>
              <Button
                type="submit"
                loading={passwordSubmitting}
                leftSection={<Icon name="save" />}
              >
                {t("settings.security.password.update", "Update password")}
              </Button>
            </Group>
          </Stack>
        </form>
      </Modal>

      <Modal
        opened={usernameModalOpen}
        onClose={() => setUsernameModalOpen(false)}
        title={t("account.changeUsername", "Change username")}
        withinPortal
        zIndex={Z_INDEX_OVER_CONFIG_MODAL}
      >
        <form onSubmit={handleUsernameSubmit}>
          <Stack gap="md">
            <Text size="sm" c="dimmed">
              {t(
                "changeCreds.changeUsername",
                "Update your username. You will be logged out after updating.",
              )}
            </Text>

            {usernameError && (
              <Alert
                icon={<Icon name="circle-alert" size="1rem" />}
                color="red"
                variant="light"
              >
                {usernameError}
              </Alert>
            )}

            <TextInput
              className={privateContentClassName}
              label={t("changeCreds.newUsername", "New Username")}
              placeholder={t("changeCreds.newUsername", "New Username")}
              value={newUsername}
              onChange={(event: React.ChangeEvent<HTMLInputElement>) =>
                setNewUsername(event.currentTarget.value)
              }
              required
            />

            <PasswordInput
              className={privateContentClassName}
              label={t("changeCreds.oldPassword", "Current Password")}
              placeholder={t("changeCreds.oldPassword", "Current Password")}
              value={currentPasswordForUsername}
              onChange={(event: React.ChangeEvent<HTMLInputElement>) =>
                setCurrentPasswordForUsername(event.currentTarget.value)
              }
              required
            />

            <Group justify="flex-end" gap="sm">
              <Button
                variant="secondary"
                onClick={() => setUsernameModalOpen(false)}
              >
                {t("common.cancel", "Cancel")}
              </Button>
              <Button
                type="submit"
                loading={usernameSubmitting}
                leftSection={<Icon name="save" />}
              >
                {t("common.save", "Save")}
              </Button>
            </Group>
          </Stack>
        </form>
      </Modal>
    </>
  );
}

export default AccountCards;
