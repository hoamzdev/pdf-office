import { Stack, Text } from "@mantine/core";
import { useTranslation } from "react-i18next";
import type { PageSnapshot } from "@editor/tools/pdfTextEditor/types";

// A page that is one big picture with no text on it: a scan with no selectable text.
function isUnreadScan(page: PageSnapshot): boolean {
  if (page.runs.length > 0) return false;
  const area = page.width * page.height;
  return page.images.some(
    (img) => img.bounds.width * img.bounds.height > area * 0.5,
  );
}

/** Explains when opened pages are scans with no editable text. */
export interface ScanHintProps {
  pages: PageSnapshot[];
}

export function ScanHint({ pages }: ScanHintProps) {
  const { t } = useTranslation();
  const scans = pages.filter(isUnreadScan).length;
  if (scans === 0) return null;
  return (
    <Stack gap={6} align="center" data-testid="pdf-editor-scan-hint">
      <Text size="xs" c="dimmed" ta="center">
        {t("pdfTextEditor.inspector.scanNoOcrHint", {
          count: scans,
          defaultValue_one:
            "This page is a scanned image with no selectable text to edit.",
          defaultValue_other:
            "{{count}} pages are scanned images with no selectable text to edit.",
        })}
      </Text>
    </Stack>
  );
}
