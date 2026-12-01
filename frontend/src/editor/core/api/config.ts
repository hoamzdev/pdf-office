import apiClient from "@editor/services/apiClient";
import { getSimulatedAppConfig } from "@editor/testing/serverExperienceSimulations";
import type { AppConfig } from "@editor/types/appConfig";
import type { EndpointAvailabilityDetails } from "@editor/types/endpointAvailability";

/** Unauthenticated and unreachable both mean "assume login is on". */
export const DEFAULT_APP_CONFIG: AppConfig = { enableLogin: true };

/**
 * Static capability catalog for the local `pdf_tools` backend.
 * Replaces Stirling's runtime `/api/v1/config/endpoints-availability`,
 * `/endpoint-enabled`, and `/group-enabled` feature-toggle endpoints.
 */
const ENABLED_ENDPOINTS = new Set<string>([
  // Browser-executed capabilities
  "sign",
  "add-image",
  "view-pdf",
  "text-editor-pdf",
  "remove-annotations",
  // General PDF endpoints
  "merge-pdfs",
  "rearrange-pages",
  "remove-pages",
  "rotate-pdf",
  "crop",
  "scale-pages",
  "multi-page-layout",
  "booklet-imposition",
  "pdf-to-single-page",
  "remove-image-pdf",
  // Split endpoints (QR divider auto-split-pdf intentionally excluded)
  "split-pages",
  "split-pdf-by-sections",
  "split-by-size-or-count",
  "split-pdf-by-chapters",
  "split-for-poster-print",
  // Misc & attachment endpoints
  "add-page-numbers",
  "remove-blanks",
  "extract-images",
  "compress-pdf",
  "auto-rotate-pdf",
  "list-attachments",
  "add-attachments",
  "rename-attachment",
  "delete-attachment",
  "extract-attachments",
  "extract-single-attachment",
  "batch-process-attachments",
  // Security endpoints
  "add-password",
  "remove-password",
  "add-watermark",
  "prepare-pdf-session",
  "restore-pdf-protection",
  // Convert endpoints implemented by PdfConvertController
  "file-to-pdf",
  "img-to-pdf",
  "pdf-to-img",
  "pdf-to-text",
  "pdf-to-rtf",
  "pdf-to-word",
  "pdf-to-presentation",
  "pdf-to-csv",
  "pdf-to-xlsx",
  "pdf-to-markdown",
  "pdf-to-xml",
  "svg-to-pdf",
  "markdown-to-pdf",
  "cbz-to-pdf",
  "pdf-to-cbz",
]);

const DISABLED_ENDPOINTS = [
  "auto-split-pdf",
  "pdf-to-html",
  "html-to-pdf",
  "pdf-to-pdfa",
  "pdf-to-ua",
  "eml-to-pdf",
  "cbr-to-pdf",
  "pdf-to-cbr",
  "ebook-to-pdf",
  "pdf-to-epub",
  "compare",
  "auto-redact",
  "multi-tool",
  "cert-sign",
  "timestamp-pdf",
  "add-stamp",
  "sanitize-pdf",
  "flatten",
  "unlock-pdf-forms",
  "change-permissions",
  "create-portfolio",
  "remove-cert-sign",
  "form-fill",
  "form-detection",
  "ocr-pdf",
  "automate",
  "auto-rename",
  "adjust-contrast",
  "repair",
  "extract-image-scans",
  "overlay-pdf",
  "replace-invert-pdf",
  "show-javascript",
  "get-info-on-pdf",
  "accessibility-report",
  "validate-signature",
  "update-metadata",
  "edit-table-of-contents",
  "classify-and-label",
] as const;

const DISABLED_REASON = "NOT_SUPPORTED_LOCALLY" as const;

const LOCAL_ENDPOINT_CATALOG: EndpointAvailabilityMap = {
  ...Object.fromEntries(
    Array.from(ENABLED_ENDPOINTS, (name) => [
      name,
      { enabled: true, reason: null },
    ]),
  ),
  ...Object.fromEntries(
    DISABLED_ENDPOINTS.map((name) => [
      name,
      { enabled: false, reason: DISABLED_REASON },
    ]),
  ),
};

const ENABLED_GROUPS = new Set<string>(["ImageMagick", "LibreOffice"]);

export async function fetchAppConfig(): Promise<AppConfig> {
  const simulated = getSimulatedAppConfig();
  if (simulated) return simulated;

  try {
    const response = await apiClient.get<AppConfig>(
      "/api/v1/config/app-config",
      { suppressErrorToast: true, skipAuthRedirect: true },
    );
    // pdf_tools always enforces login and intentionally omits enableLogin.
    return { ...response.data, enableLogin: true };
  } catch (error) {
    // 401 is an answer, not a failure: the app runs unauthenticated.
    if ((error as { response?: { status?: number } })?.response?.status === 401)
      return DEFAULT_APP_CONFIG;
    throw error;
  }
}

export type EndpointAvailabilityMap = Record<
  string,
  EndpointAvailabilityDetails
>;

export async function fetchEndpointsAvailability(): Promise<EndpointAvailabilityMap> {
  return LOCAL_ENDPOINT_CATALOG;
}

export async function fetchEndpointEnabled(endpoint: string): Promise<boolean> {
  return LOCAL_ENDPOINT_CATALOG[endpoint]?.enabled ?? false;
}

export interface FooterInfo {
  analyticsEnabled?: boolean;
  termsAndConditions?: string;
  privacyPolicy?: string;
  accessibilityStatement?: string;
  cookiePolicy?: string;
  impressum?: string;
}

/** Public — no authentication required. */
export async function fetchFooterInfo(): Promise<FooterInfo> {
  try {
    const response = await apiClient.get<FooterInfo>(
      "/api/v1/ui-data/footer-info",
      { suppressErrorToast: true },
    );
    return response.data;
  } catch (error) {
    // Toasts are suppressed here, so the failure would otherwise be silent.
    console.error("[api/config] footer-info failed:", error);
    throw error;
  }
}

export async function fetchGroupEnabled(group: string): Promise<boolean> {
  return ENABLED_GROUPS.has(group);
}
