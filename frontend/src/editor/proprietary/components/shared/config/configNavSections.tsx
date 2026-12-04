import React from "react";
import { useTranslation } from "react-i18next";
import {
  useConfigNavSections as useCoreConfigNavSections,
  extendPreferences,
  ConfigNavSection,
} from "@editor-core/components/shared/config/configNavSections";
import AccountCards from "@editor-core/components/shared/config/configSections/preferences/AccountCards";

export const useConfigNavSections = (
  isAdmin: boolean = false,
  runningEE: boolean = false,
  loginEnabled: boolean = false,
  onRequestClose: () => void = () => {},
  showSettingsWhenNoLogin: boolean = true,
): ConfigNavSection[] => {
  useTranslation();

  const coreSections = useCoreConfigNavSections(
    isAdmin,
    runningEE,
    loginEnabled,
    onRequestClose,
    showSettingsWhenNoLogin,
  );
  return extendPreferences(coreSections, {
    hideAdminBanner: true,
    ...(loginEnabled ? { accountSlot: <AccountCards /> } : {}),
  });
};

export type {
  ConfigNavSection,
  ConfigNavItem,
  ConfigColors,
} from "@editor-core/components/shared/config/configNavSections";
