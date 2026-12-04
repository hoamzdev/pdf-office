import { useState, type ReactNode } from "react";
import { useQuery } from "@tanstack/react-query";
import { Modal, Stack, Text } from "@mantine/core";
import { useTranslation } from "react-i18next";
import { useAuth } from "@editor/auth/UseSession";
import { useAppConfig } from "@editor/contexts/AppConfigContext";
import { useAccountLogout } from "@editor/extensions/accountLogout";
import { accountService } from "@editor/services/accountService";
import { withBasePath } from "@editor/constants/app";
import { DEFAULT_RUNTIME_STATE } from "@editor/components/onboarding/orchestrator/onboardingConfig";
import StaticOnboardingSlide from "@editor/components/onboarding/StaticOnboardingSlide";
import { Button } from "@editor/ui/Button";
import { Z_INDEX_ONBOARDING_CARD } from "@editor/styles/zIndex";
import {
  ServerSetupGate,
  ServerSetupLoading,
  useServerSetupPending,
} from "@editor/components/startup/ServerSetupGate";

/** Rechecks setup on app entry. */
export function StartupSetup({ children }: { children: ReactNode }) {
  const { t } = useTranslation();
  const { config } = useAppConfig();
  const { user, signOut, isAnonymous } = useAuth();
  const accountLogout = useAccountLogout();
  const [passwordChangedInSetup, setPasswordChangedInSetup] = useState(false);
  const serverSetupPending = useServerSetupPending();
  const loginEnabled = config?.enableLogin === true;

  const requirements = useQuery({
    queryKey: ["startup", "requirements", user?.id, loginEnabled],
    queryFn: async () => {
      if (!loginEnabled || !user || isAnonymous) return null;
      const [account, login] = await Promise.all([
        accountService.getAccountData(),
        accountService.getLoginPageData(),
      ]);
      return { account, login };
    },
    staleTime: 0,
    refetchOnMount: "always",
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
    retry: false,
  });

  const handlePasswordChanged = async () => {
    await accountLogout({
      signOut,
      redirectToLogin: () => window.location.assign(withBasePath("/login")),
    });
  };

  if (requirements.isPending || requirements.isFetching) {
    return <ServerSetupLoading />;
  }

  if (requirements.isError) {
    return (
      <Modal
        opened
        onClose={() => {}}
        withCloseButton={false}
        closeOnEscape={false}
        closeOnClickOutside={false}
        title={t("common.error", "Error")}
        zIndex={Z_INDEX_ONBOARDING_CARD}
        centered
      >
        <Stack>
          <Text role="alert">{requirements.error.message}</Text>
          <Button onClick={() => void requirements.refetch()}>
            {t("common.retry", "Retry")}
          </Button>
        </Stack>
      </Modal>
    );
  }

  const runtimeState = DEFAULT_RUNTIME_STATE;
  const { account, login } = requirements.data ?? {};
  const mustChangePassword =
    account?.changeCredsFlag === true && !passwordChangedInSetup;
  if (mustChangePassword && !serverSetupPending) {
    return (
      <StaticOnboardingSlide
        key="first-login"
        slideId="first-login"
        runtimeState={runtimeState}
        params={{
          firstLoginUsername: account.username,
          onPasswordChanged: handlePasswordChanged,
          usingDefaultCredentials: login?.showDefaultCredentials,
        }}
        onSkip={() => {}}
        allowDismiss={false}
        onAction={() => {}}
      />
    );
  }

  return (
    <ServerSetupGate
      passwordChange={
        mustChangePassword
          ? { usingDefaultCredentials: login?.showDefaultCredentials === true }
          : undefined
      }
      onPasswordChanged={() => setPasswordChangedInSetup(true)}
    >
      {children}
    </ServerSetupGate>
  );
}
