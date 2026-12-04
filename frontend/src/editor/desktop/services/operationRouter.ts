import i18n from "@editor/i18n";
import {
  isLocalProcessingOnly,
  requiresOffDeviceProcessing,
  documentPrivacyError,
} from "@editor/services/documentPrivacyService";
import { authService } from "@editor/services/authService";
import {
  connectionModeService,
  type ConnectionMode,
} from "@editor/services/connectionModeService";
import { tauriBackendService } from "@editor/services/tauriBackendService";
import { endpointAvailabilityService } from "@editor/services/endpointAvailabilityService";
import { selfHostedServerMonitor } from "@editor/services/selfHostedServerMonitor";
import {
  CONVERSION_ENDPOINTS,
  ENDPOINT_NAMES,
} from "@editor/constants/convertConstants";

export type ExecutionTarget = "local" | "remote";

/** Where a standalone tool runs in `mode`, before any per-endpoint capability fallback. */
export function executionTargetFor(mode: ConnectionMode): ExecutionTarget {
  return mode === "local" ? "local" : "remote";
}

export class OperationRouter {
  private static instance: OperationRouter;

  static getInstance(): OperationRouter {
    if (!OperationRouter.instance) {
      OperationRouter.instance = new OperationRouter();
    }
    return OperationRouter.instance;
  }

  private isServerAutomationEndpoint(endpoint = ""): boolean {
    const path = endpoint.startsWith("http")
      ? new URL(endpoint).pathname
      : endpoint;
    return /^\/api\/v1\/(policies|processing-folders|automation|pipeline)(?:[/?]|$)/.test(
      path,
    );
  }

  /** Resolves the authenticated server; automation must never fall back to the bundled backend. */
  async getConnectedServerBaseUrl(): Promise<string> {
    if (await isLocalProcessingOnly()) throw documentPrivacyError();
    const mode = await connectionModeService.getCurrentMode();
    await authService.awaitRefreshIfInProgress();
    if (mode === "local" || !(await authService.isAuthenticated())) {
      throw new Error(
        i18n.t(
          "localMode.automationUnavailable",
          "Sign in to a self-hosted server to use processing folders and pipelines.",
        ),
      );
    }
    const url = (await connectionModeService.getServerConfig())?.url;
    if (!url) throw new Error("Server configuration not found");
    return url.replace(/\/$/, "");
  }

  /** Standalone tools route by connection mode. Automation endpoints never reach here —
   *  getBaseUrl resolves those via getConnectedServerBaseUrl before this is consulted. */
  async getExecutionTarget(): Promise<ExecutionTarget> {
    return executionTargetFor(await connectionModeService.getCurrentMode());
  }

  /**
   * Check if endpoint is a tool endpoint (vs team/admin/config endpoints)
   * @param endpoint - The endpoint path to check
   * @returns true if endpoint is a tool endpoint
   */
  private isToolEndpoint(endpoint: string): boolean {
    const toolPatterns = [
      /^\/api\/v1\/general\//,
      /^\/api\/v1\/convert\//,
      /^\/api\/v1\/misc\//,
      /^\/api\/v1\/security\//,
      /^\/api\/v1\/filter\//,
      /^\/api\/v1\/multi-tool\//,
      /^\/api\/v1\/ui-data\//, // UI data endpoints for tools (e.g., OCR languages)
    ];

    return toolPatterns.some((pattern) => pattern.test(endpoint));
  }

  /**
   * Extract endpoint name from endpoint path
   * @param endpoint - The endpoint path
   * @returns Endpoint name for backend capability checks
   *
   * Examples:
   * - "/api/v1/ui-data/ocr-pdf" -> "ocr-pdf"
   * - "/api/v1/misc/repair" -> "repair"
   * - "/api/v1/general/merge-pdfs" -> "merge-pdfs"
   * - "/api/v1/convert/pdf/presentation" -> "pdf-to-presentation"
   */
  private extractEndpointName(endpoint: string): string {
    // UI data endpoints: /api/v1/ui-data/{endpoint-name}
    const uiDataMatch = endpoint.match(/^\/api\/v1\/ui-data\/(.+)$/);
    if (uiDataMatch) {
      return uiDataMatch[1];
    }

    // Convert endpoints: Use reverse lookup from actual constants
    if (endpoint.startsWith("/api/v1/convert/")) {
      // Find the key in CONVERSION_ENDPOINTS that matches this path
      for (const [key, path] of Object.entries(CONVERSION_ENDPOINTS)) {
        if (path === endpoint) {
          // Use that key to get the endpoint name from ENDPOINT_NAMES
          return ENDPOINT_NAMES[key as keyof typeof ENDPOINT_NAMES];
        }
      }
      // Fallback to pattern-based extraction if not found in constants
      const convertMatch = endpoint.match(
        /^\/api\/v1\/convert\/([^/]+)\/([^/]+)$/,
      );
      if (convertMatch) {
        const [, from, to] = convertMatch;
        return `${from}-to-${to}`;
      }
    }

    // Tool operation endpoints: /api/v1/{category}/{endpoint-name}
    const toolMatch = endpoint.match(
      /^\/api\/v1\/(?:general|misc|security|filter|multi-tool)\/(.+)$/,
    );
    if (toolMatch) {
      return toolMatch[1];
    }

    // Not a recognized pattern, return as-is
    return endpoint;
  }

  /** The caller's endpoint key wins: one URL can serve several (PDF to text and to RTF). */
  private capabilityKey(operation: string, endpointName?: string): string {
    return endpointName || this.extractEndpointName(operation);
  }

  /**
   * Gets the base URL for an operation based on execution target
   * Enhanced with capability-based routing for tools not supported locally
   * @param operation - The operation endpoint path (for endpoint classification)
   * @param endpointName - Backend endpoint key, when the URL alone does not identify it
   * @returns Base URL for API calls
   */
  async getBaseUrl(operation?: string, endpointName?: string): Promise<string> {
    if (await isLocalProcessingOnly()) {
      if (operation && requiresOffDeviceProcessing(operation))
        throw documentPrivacyError();
      const localUrl = tauriBackendService.getBackendUrl();
      if (!localUrl)
        throw new Error(
          "Backend URL not available - backend may still be starting",
        );
      if (
        operation &&
        this.isToolEndpoint(operation) &&
        !(await endpointAvailabilityService.isEndpointSupportedLocally(
          this.capabilityKey(operation, endpointName),
          localUrl,
        ))
      ) {
        throw documentPrivacyError();
      }
      return localUrl.replace(/\/$/, "");
    }
    if (this.isServerAutomationEndpoint(operation)) {
      return this.getConnectedServerBaseUrl();
    }
    const mode = await connectionModeService.getCurrentMode();

    // Local-only mode: route everything to local backend; open settings if tool unavailable
    if (mode === "local") {
      if (operation && this.isToolEndpoint(operation)) {
        const endpointToCheck = this.capabilityKey(operation, endpointName);
        const backendUrl = tauriBackendService.getBackendUrl();
        if (backendUrl) {
          const supportedLocally =
            await endpointAvailabilityService.isEndpointSupportedLocally(
              endpointToCheck,
              backendUrl,
            );
          if (!supportedLocally) {
            // Open the connection settings so the user can sign in
            window.dispatchEvent(
              new CustomEvent("appConfig:navigate", {
                detail: { key: "connectionMode" },
              }),
            );
            throw new Error(
              i18n.t(
                "localMode.toolUnavailable",
                "This tool requires a self-hosted server connection.",
              ),
            );
          }
        }
      }
      const backendUrl = tauriBackendService.getBackendUrl();
      if (!backendUrl) {
        throw new Error(
          "Backend URL not available - backend may still be starting",
        );
      }
      return backendUrl.replace(/\/$/, "");
    }

    // Self-hosted fallback: when the remote server is offline, route tool endpoints
    // to the local bundled backend if it supports them.
    if (mode === "selfhosted" && operation && this.isToolEndpoint(operation)) {
      const { status } = selfHostedServerMonitor.getSnapshot();
      if (status === "offline") {
        const endpointToCheck = this.capabilityKey(operation, endpointName);
        const localUrl = tauriBackendService.getBackendUrl();
        if (localUrl) {
          const supportedLocally =
            await endpointAvailabilityService.isEndpointSupportedLocally(
              endpointToCheck,
              localUrl,
            );
          if (supportedLocally) {
            console.debug(
              `[operationRouter] Self-hosted server offline, routing ${operation} to local backend`,
            );
            return localUrl.replace(/\/$/, "");
          }
        }
        throw new Error(
          i18n.t(
            "selfHosted.offline.toolNotAvailableLocally",
            'Your HVH PDF server is offline and "{{endpoint}}" is not available on the local backend.',
            { endpoint: endpointToCheck },
          ),
        );
      }
    }

    // Existing logic for local/remote routing
    const target = await this.getExecutionTarget();

    if (target === "local") {
      // Use dynamically assigned port from backend service
      const backendUrl = tauriBackendService.getBackendUrl();
      if (!backendUrl) {
        throw new Error(
          "Backend URL not available - backend may still be starting",
        );
      }
      // Strip trailing slash to avoid double slashes in URLs
      return backendUrl.replace(/\/$/, "");
    }

    // Remote: get from server config
    const serverConfig = await connectionModeService.getServerConfig();
    if (!serverConfig) {
      console.warn("No server config found");
      throw new Error("Server configuration not found");
    }

    // Strip trailing slash to avoid double slashes in URLs
    return serverConfig.url.replace(/\/$/, "");
  }

  /**
   * Checks if we're currently in self-hosted mode
   */
  async isSelfHostedMode(): Promise<boolean> {
    const mode = await connectionModeService.getCurrentMode();
    return mode === "selfhosted";
  }

  async isSaaSMode(): Promise<boolean> {
    return false;
  }

  async shouldSkipBackendReadyCheck(
    endpoint?: string,
    _endpointName?: string,
  ): Promise<boolean> {
    if (await isLocalProcessingOnly()) return false;
    if (this.isServerAutomationEndpoint(endpoint)) return true;
    if (endpoint?.startsWith("http")) return true;
    return false;
  }

  async willRouteToSaaS(_endpoint: string): Promise<boolean> {
    return false;
  }

  // Future enhancement: operation classification
  // private isSimpleOperation(operation: string): boolean {
  //   const simpleOperations = [
  //     'rotate',
  //     'merge',
  //     'split',
  //     'extract-pages',
  //     'remove-pages',
  //     'reorder-pages',
  //     'metadata',
  //   ];
  //   return simpleOperations.includes(operation);
  // }
}

export const operationRouter = OperationRouter.getInstance();
