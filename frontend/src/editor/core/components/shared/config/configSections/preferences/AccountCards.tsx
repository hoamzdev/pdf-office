import React, { useCallback, useMemo, useState } from "react";
import { Icon } from "@editor/ui/Icon";
import { Avatar } from "@editor/ui/Avatar";
import { SettingsCard } from "@editor/components/shared/config/SettingsCard";
import {
  Alert,
  Group,
  Modal,
  PasswordInput,
  Stack,
  Text,
  TextInput,
} from "@mantine/core";
import { Button } from "@editor/ui/Button";
import { useTranslation } from "react-i18next";
import { alert as showToast } from "@editor/components/toast";
import { useAuth } from "@editor/auth/UseSession";
import { useAccountIdentity } from "@editor/hooks/useAccountIdentity";
import { accountService } from "@editor/services/accountService";
import { redirectToLogin as openLoginPrompt } from "@editor/services/authPrompt";
import { Z_INDEX_OVER_CONFIG_MODAL } from "@editor/styles/zIndex";
import { useAccountLogout } from "@editor/extensions/accountLogout";
import { privateContentClassName } from "@editor/components/shared/privateContentClassName";
import "@editor/components/shared/config/configSections/preferences/AccountCards.css";

/** The signed-in user's shape is layer-specific, so read fields defensively. */
function userField(source: unknown, key: string): string | undefined {
  if (!source || typeof source !== "object") return undefined;
  const value = (source as Record<string, unknown>)[key];
  return typeof value === "string" ? value : undefined;
}

/**
 * The Account card of the Preferences page (profile summary, credentials, session).
 * MFA is omitted because the local pdf_tools backend does not implement MFA.
 */
export function AccountCards() {
  const { t } = useTranslation();
  const { user, signOut } = useAuth();
  const { displayName: identityName, profilePictureUrl } = useAccountIdentity();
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

  const email = userField(user, "email");
  const rawUsername = userField(user, "username");
  const safeUsername =
    rawUsername && !/^google_[0-9a-f]{32}$/i.test(rawUsername)
      ? rawUsername
      : undefined;

  const primaryName = useMemo(() => {
    const explicit = userField(user, "displayName");
    return explicit || safeUsername || email || identityName;
  }, [email, identityName, safeUsername, user]);

  const secondaryLine = useMemo(() => {
    if (email && email !== primaryName) return email;
    if (safeUsername && safeUsername !== primaryName) return `@${safeUsername}`;
    return undefined;
  }, [email, primaryName, safeUsername]);

  const redirectToLogin = useCallback(() => {
    openLoginPrompt();
  }, []);

  const handleLogout = useCallback(async () => {
    await accountLogout({ signOut, redirectToLogin });
  }, [accountLogout, redirectToLogin, signOut]);

  const closePasswordModal = () => {
    setPasswordModalOpen(false);
    setPasswordError("");
  };

  const closeUsernameModal = () => {
    setUsernameModalOpen(false);
    setUsernameError("");
  };

  if (!user) {
    return (
      <SettingsCard
        id="account"
        title={t("account.accountSettings", "Account")}
        description={t("account.notSignedIn", "Not signed in")}
      >
        <div className="account-card">
          <div className="account-card__guest">
            <div className="account-card__identity">
              <span className="account-card__guest-icon" aria-hidden="true">
                <Icon name="user" size={20} />
              </span>
              <div className="account-card__meta">
                <p className="account-card__name">
                  {t("account.notSignedIn", "Not signed in")}
                </p>
                <p className="account-card__sub">
                  {t(
                    "account.guestDescription",
                    "Sign in to unlock PDF editing and conversion tools.",
                  )}
                </p>
              </div>
            </div>
            <Button
              leftSection={<Icon name="log-in" size={16} />}
              onClick={redirectToLogin}
            >
              {t("login.title", "Sign in")}
            </Button>
          </div>
        </div>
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
        <div className="account-card">
          {/* Profile Hero */}
          <div className="account-card__hero">
            <div className="account-card__identity">
              <span className="account-card__avatar-ring">
                <Avatar
                  src={profilePictureUrl ?? undefined}
                  name={primaryName}
                  size="lg"
                  tone="blue"
                />
              </span>
              <div className="account-card__meta">
                <div className="account-card__name-row">
                  <p
                    className={`account-card__name ${privateContentClassName}`}
                  >
                    {primaryName}
                  </p>
                  <span
                    className={`account-card__badge ${
                      isSsoUser
                        ? "account-card__badge--sso"
                        : "account-card__badge--password"
                    }`}
                  >
                    <Icon name="shield-check" size={12} />
                    {isSsoUser
                      ? t("account.authMethod.sso", "Google / SSO")
                      : t("account.authMethod.password", "Password")}
                  </span>
                </div>
                {secondaryLine && (
                  <p
                    className={`account-card__sub ${privateContentClassName}`}
                  >
                    {secondaryLine}
                  </p>
                )}
              </div>
            </div>
          </div>

          {/* Action Rows */}
          <div className="account-card__rows">
            {isSsoUser ? (
              <div className="account-card__sso-notice">
                <Alert
                  icon={<Icon name="info" size="1rem" />}
                  color="blue"
                  variant="light"
                  radius="md"
                >
                  {t(
                    "changeCreds.ssoManaged",
                    "Your account is managed by your identity provider.",
                  )}
                </Alert>
              </div>
            ) : (
              <>
                <div className="account-card__row">
                  <div className="account-card__row-left">
                    <span className="account-card__row-icon" aria-hidden="true">
                      <Icon name="pencil" size={16} />
                    </span>
                    <div className="account-card__row-text">
                      <p className="account-card__row-title">
                        {t("account.changeUsername", "Change username")}
                      </p>
                      <p
                        className={`account-card__row-desc ${privateContentClassName}`}
                      >
                        {safeUsername || primaryName}
                      </p>
                    </div>
                  </div>
                  <Button
                    variant="secondary"
                    size="sm"
                    onClick={() => setUsernameModalOpen(true)}
                  >
                    {t("common.edit", "Edit")}
                  </Button>
                </div>

                <div className="account-card__row">
                  <div className="account-card__row-left">
                    <span className="account-card__row-icon" aria-hidden="true">
                      <Icon name="key" size={16} />
                    </span>
                    <div className="account-card__row-text">
                      <p className="account-card__row-title">
                        {t("settings.security.title", "Change password")}
                      </p>
                      <p className="account-card__row-desc">
                        {t(
                          "settings.security.password.subtitle",
                          "Update your password to keep your account secure.",
                        )}
                      </p>
                    </div>
                  </div>
                  <Button
                    variant="secondary"
                    size="sm"
                    onClick={() => setPasswordModalOpen(true)}
                  >
                    {t("settings.security.password.update", "Update password")}
                  </Button>
                </div>
              </>
            )}

            <div className="account-card__row">
              <div className="account-card__row-left">
                <span
                  className="account-card__row-icon account-card__row-icon--danger"
                  aria-hidden="true"
                >
                  <Icon name="log-out" size={16} />
                </span>
                <div className="account-card__row-text">
                  <p className="account-card__row-title">
                    {t("settings.general.logout", "Log out")}
                  </p>
                  <p className="account-card__row-desc">
                    {t(
                      "account.logoutDescription",
                      "End your current session on this device.",
                    )}
                  </p>
                </div>
              </div>
              <Button
                variant="secondary"
                accent="danger"
                size="sm"
                leftSection={<Icon name="log-out" size={15} />}
                onClick={handleLogout}
              >
                {t("settings.general.logout", "Log out")}
              </Button>
            </div>
          </div>
        </div>
      </SettingsCard>

      <Modal
        opened={passwordModalOpen}
        onClose={closePasswordModal}
        title={t("settings.security.title", "Change password")}
        centered
        radius="lg"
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
                radius="md"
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
              autoComplete="current-password"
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
              autoComplete="new-password"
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
              autoComplete="new-password"
              value={confirmPassword}
              onChange={(event) =>
                setConfirmPassword(event.currentTarget.value)
              }
              required
            />

            <Group justify="flex-end" gap="sm" mt="xs">
              <Button variant="secondary" onClick={closePasswordModal}>
                {t("common.cancel", "Cancel")}
              </Button>
              <Button
                type="submit"
                loading={passwordSubmitting}
                leftSection={<Icon name="save" size={16} />}
              >
                {t("settings.security.password.update", "Update password")}
              </Button>
            </Group>
          </Stack>
        </form>
      </Modal>

      <Modal
        opened={usernameModalOpen}
        onClose={closeUsernameModal}
        title={t("account.changeUsername", "Change username")}
        centered
        radius="lg"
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
                radius="md"
              >
                {usernameError}
              </Alert>
            )}

            <TextInput
              className={privateContentClassName}
              label={t("changeCreds.newUsername", "New Username")}
              placeholder={t("changeCreds.newUsername", "New Username")}
              autoComplete="username"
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
              autoComplete="current-password"
              value={currentPasswordForUsername}
              onChange={(event: React.ChangeEvent<HTMLInputElement>) =>
                setCurrentPasswordForUsername(event.currentTarget.value)
              }
              required
            />

            <Group justify="flex-end" gap="sm" mt="xs">
              <Button variant="secondary" onClick={closeUsernameModal}>
                {t("common.cancel", "Cancel")}
              </Button>
              <Button
                type="submit"
                loading={usernameSubmitting}
                leftSection={<Icon name="save" size={16} />}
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
