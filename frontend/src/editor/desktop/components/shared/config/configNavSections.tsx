import { useTranslation } from "react-i18next";
import { useState, useEffect } from "react";
import { useConfigNavSections as useProprietaryConfigNavSections } from "@editor-proprietary/components/shared/config/configNavSections";
import {
  ConfigNavSection,
  extendPreferences,
} from "@editor-core/components/shared/config/configNavSections";
import { ConnectionSettings } from "@editor/components/ConnectionSettings";
import DesktopGeneralSection from "@editor/components/shared/config/configSections/GeneralSection";
import { connectionModeService } from "@editor/services/connectionModeService";
import { authService } from "@editor/services/authService";

export type {
  ConfigNavSection,
  ConfigNavItem,
} from "@editor-core/components/shared/config/configNavSections";

/**
 * Hook version of desktop config nav sections with proper i18n support
 */
export const useConfigNavSections = (
  isAdmin: boolean = false,
  runningEE: boolean = false,
  loginEnabled: boolean = false,
  onRequestClose: () => void = () => {},
  showSettingsWhenNoLogin: boolean = true,
): ConfigNavSection[] => {
  const { t } = useTranslation();

  const [connectionMode, setConnectionMode] = useState<string | null>(null);
  const [isAuthenticated, setIsAuthenticated] = useState<boolean>(false);

  useEffect(() => {
    let active = true;
    void connectionModeService.getCurrentMode().then(
      (mode) => {
        if (active) setConnectionMode(mode);
      },
      () => undefined,
    );
    const unsubscribe = connectionModeService.subscribeToModeChanges((config) =>
      setConnectionMode(config.mode),
    );
    return () => {
      active = false;
      unsubscribe();
    };
  }, []);

  // Subscribe to auth changes
  useEffect(() => {
    const unsubscribe = authService.subscribeToAuth((status) => {
      setIsAuthenticated(status === "authenticated");
    });
    return unsubscribe;
  }, []);

  const isLocalMode = connectionMode === "local";

  // Account cards and the server-setup banner concern a self-hosted server, so
  // local mode drops them; desktop adds file defaults and update controls.
  const isSelfHostedMode = connectionMode === "selfhosted";
  const sections = extendPreferences(
    useProprietaryConfigNavSections(
      isAdmin,
      runningEE,
      loginEnabled,
      onRequestClose,
      showSettingsWhenNoLogin,
    ),
    {
      hideAdminBanner: !isSelfHostedMode,
      ...(isSelfHostedMode && isAuthenticated
        ? {}
        : { accountSlot: undefined }),
    },
    DesktopGeneralSection,
  );

  const connectionModeSection: ConfigNavSection = {
    title: t("settings.connection.title", "Connection Mode"),
    items: [
      {
        key: "connectionMode",
        label: t("settings.connection.title", "Connection Mode"),
        description: t(
          "settings.connection.description",
          "Work locally on this machine or connect the app to a HVH PDF server.",
        ),
        icon: "cloud",
        component: <ConnectionSettings />,
      },
    ],
  };

  // In local mode only show Preferences + Connection Mode — everything
  // else requires a server and will 500 or show irrelevant admin UI.
  if (isLocalMode) {
    const result: ConfigNavSection[] = [];
    if (sections.length > 0) result.push(sections[0]);
    result.push(connectionModeSection);
    return result;
  }

  // Build the result array explicitly instead of splice with hardcoded indices (#18).
  const result: ConfigNavSection[] = [];

  // Preferences is always first
  if (sections.length > 0) result.push(sections[0]);

  // Connection Mode always sits immediately after Preferences
  result.push(connectionModeSection);

  // Append remaining proprietary sections.
  for (const section of sections.slice(1)) {
    if (section.items.length === 0) continue;
    result.push(section);
  }

  return result;
};
