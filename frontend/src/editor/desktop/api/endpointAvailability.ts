import {
  fetchEndpointEnabled as fetchCoreEndpointEnabled,
  fetchEndpointsAvailability as fetchCoreEndpointsAvailability,
} from "@editor-core/api/config";
import { tauriBackendService } from "@editor/services/tauriBackendService";
import { selfHostedServerMonitor } from "@editor/services/selfHostedServerMonitor";
import type { EndpointAvailabilityDetails } from "@editor/types/endpointAvailability";

export type EndpointAvailabilityMap = Record<
  string,
  EndpointAvailabilityDetails
>;

/** Self-hosted server down, but a local bundled backend is reachable. */
export function isSelfHostedOffline(): boolean {
  return (
    selfHostedServerMonitor.getSnapshot().status === "offline" &&
    !!tauriBackendService.getBackendUrl()
  );
}

/**
 * Resolve availability against the static pdf_tools backend catalog.
 * Avoids hitting Stirling's removed /endpoints-availability and /endpoint-enabled APIs.
 */
export async function resolveEndpointsAvailability(
  _endpoints: string[],
): Promise<EndpointAvailabilityMap> {
  return fetchCoreEndpointsAvailability();
}

export async function resolveEndpointEnabled(
  endpoint: string,
): Promise<boolean> {
  return fetchCoreEndpointEnabled(endpoint);
}
