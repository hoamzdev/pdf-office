import {
  AccountAccessForm,
  type AccountAccessFormProps,
} from "@editor/auth/ui/AccountAccessForm";
import { authService, type UserInfo } from "@editor/services/authService";
import type { SSOProviderConfig } from "@editor/services/connectionModeService";

interface SelfHostedLoginScreenProps extends Omit<
  AccountAccessFormProps,
  "providers" | "onOAuthLogin"
> {
  serverUrl: string;
  enabledOAuthProviders?: SSOProviderConfig[];
  onOAuthSuccess: (userInfo: UserInfo) => Promise<void>;
}

/** Native transport; the form and its styles are shared with the web routes. */
export function SelfHostedLoginScreen({
  serverUrl,
  enabledOAuthProviders,
  onOAuthSuccess,
  ...props
}: SelfHostedLoginScreenProps) {
  return (
    <AccountAccessForm
      {...props}
      providers={enabledOAuthProviders}
      onOAuthLogin={async (path) => {
        const user = await authService.loginWithSelfHostedOAuth(
          path,
          serverUrl,
        );
        await onOAuthSuccess(user);
      }}
    />
  );
}
