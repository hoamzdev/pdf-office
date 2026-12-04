import { isValidElement, type ComponentType } from "react";
import { useTranslation } from "react-i18next";
import type { TFunction } from "i18next";
import PreferencesSection, {
  type PreferencesSectionProps,
} from "@editor/components/shared/config/configSections/preferences/PreferencesSection";
import type {
  ConfigNavItem,
  ConfigNavSection,
} from "@editor/components/shared/config/types";

// Re-exported for the many existing importers; the definitions live in
// config/types so type-only consumers don't pull the section tree in.
export type { ConfigNavItem, ConfigNavSection };

export interface ConfigColors {
  navBg: string;
  sectionTitle: string;
  navItem: string;
  navItemActive: string;
  navItemActiveBg: string;
  contentBg: string;
  headerBorder: string;
}

/** Nav key of the Preferences page every flavor shares. */
export const PREFERENCES_ITEM_KEY = "general";

export function createPreferencesNavSection(
  t: TFunction<"translation", undefined>,
  props: PreferencesSectionProps = {},
): ConfigNavSection {
  return {
    id: "preferences",
    title: t("settings.preferences.title", "Preferences"),
    items: [
      {
        key: PREFERENCES_ITEM_KEY,
        label: t("settings.general.title", "General"),
        description: t(
          "settings.preferences.description",
          "How the editor looks and behaves for you, and your account.",
        ),
        icon: "sliders-horizontal",
        component: <PreferencesSection {...props} />,
      },
    ],
  };
}

/**
 * Lays `extra` over the Preferences page's props so layers compose, not clobber.
 * `Page` swaps in a wrapper for extras that need hooks; omitted, the page is kept.
 */
export function extendPreferences(
  sections: ConfigNavSection[],
  extra: PreferencesSectionProps,
  Page?: ComponentType<PreferencesSectionProps>,
): ConfigNavSection[] {
  return sections.map((section) => ({
    ...section,
    items: section.items.map((item) => {
      if (item.key !== PREFERENCES_ITEM_KEY) return item;
      const current = isValidElement<PreferencesSectionProps>(item.component)
        ? item.component
        : null;
      const Component =
        Page ??
        (current?.type as ComponentType<PreferencesSectionProps> | undefined) ??
        PreferencesSection;
      return {
        ...item,
        component: <Component {...current?.props} {...extra} />,
      };
    }),
  }));
}

export const useConfigNavSections = (
  _isAdmin: boolean = false,
  _runningEE: boolean = false,
  _loginEnabled: boolean = false,
  _onRequestClose: () => void = () => {},
  _showSettingsWhenNoLogin: boolean = true,
): ConfigNavSection[] => {
  const { t } = useTranslation();

  return [createPreferencesNavSection(t)];
};
