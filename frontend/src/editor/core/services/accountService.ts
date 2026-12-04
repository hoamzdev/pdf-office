import apiClient from "@editor/services/apiClient";

export interface AccountData {
  username: string;
  displayName?: string | null;
  avatarUrl?: string | null;
  role: string;
  settings: string; // JSON string of settings
  changeCredsFlag: boolean;
  oAuth2Login: boolean;
  saml2Login: boolean;
}

export interface LoginPageData {
  showDefaultCredentials: boolean;
  firstTimeSetup: boolean;
  enableLogin: boolean;
  ssoAutoLogin?: boolean;
}

/**
 * Account Service
 * Provides functions to interact with account-related backend APIs
 */
export const accountService = {
  /**
   * Get login page data (includes showDefaultCredentials flag)
   * This is a public endpoint - doesn't require authentication
   */
  async getLoginPageData(): Promise<LoginPageData> {
    // Also auto-called by onboarding when a stale hvh_jwt exists; a 401
    // must never trigger the global login redirect.
    const response = await apiClient.get<LoginPageData>(
      "/api/v1/proprietary/ui-data/login",
      { suppressErrorToast: true, skipAuthRedirect: true },
    );
    return response.data;
  },

  /**
   * Get current user account data
   */
  async getAccountData(): Promise<AccountData> {
    const response = await apiClient.get<AccountData>(
      "/api/v1/proprietary/ui-data/account",
      { suppressErrorToast: true, skipAuthRedirect: true },
    );
    return response.data;
  },

  /**
   * Change user password
   */
  async changePassword(
    currentPassword: string,
    newPassword: string,
  ): Promise<void> {
    const formData = new FormData();
    formData.append("currentPassword", currentPassword);
    formData.append("newPassword", newPassword);
    await apiClient.post("/api/v1/user/change-password", formData);
  },

  /**
   * Change user password on first login (resets firstLogin flag)
   */
  async changePasswordOnLogin(
    currentPassword: string,
    newPassword: string,
    confirmPassword: string,
  ): Promise<void> {
    const formData = new FormData();
    formData.append("currentPassword", currentPassword);
    formData.append("newPassword", newPassword);
    formData.append("confirmPassword", confirmPassword);
    await apiClient.post("/api/v1/user/change-password-on-login", formData, {
      responseType: "json",
    });
  },

  /**
   * Change username
   */
  async changeUsername(
    newUsername: string,
    currentPassword: string,
  ): Promise<void> {
    const formData = new FormData();
    formData.append("currentPasswordChangeUsername", currentPassword);
    formData.append("newUsername", newUsername);
    await apiClient.post("/api/v1/user/change-username", formData);
  },
};
