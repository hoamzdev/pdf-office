import { useMemo } from "react";
import { useLogoAssets } from "@editor/hooks/useLogoAssets";

/** Theme-specific no-text logo SVG URLs under the `modern-logo` folder. */
export function useLogoPath(): { dark: string; light: string } {
  const { folderPath } = useLogoAssets();

  return useMemo(
    () => ({
      dark: `${folderPath}/HVHPDFLogoNoTextDark.svg`,
      light: `${folderPath}/HVHPDFLogoNoTextLight.svg`,
    }),
    [folderPath],
  );
}
