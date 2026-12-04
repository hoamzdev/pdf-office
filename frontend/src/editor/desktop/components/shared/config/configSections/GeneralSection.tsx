import React from "react";
import PreferencesSection, {
  type PreferencesSectionProps,
} from "@editor-core/components/shared/config/configSections/preferences/PreferencesSection";

/**
 * Desktop Preferences page without the unused Software Updates section.
 */
const GeneralSection: React.FC<PreferencesSectionProps> = (props) => {
  return <PreferencesSection {...props} hideUpdateSection />;
};

export default GeneralSection;
