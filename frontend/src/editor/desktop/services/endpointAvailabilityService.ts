import { resolveEndpointEnabled } from "@editor/api/endpointAvailability";

/**
 * Service for checking endpoint availability on the local pdf_tools backend.
 * Resolves against the static LOCAL_ENDPOINT_CATALOG instead of calling
 * removed `/api/v1/config/endpoints-availability`.
 */
export class EndpointAvailabilityService {
  private localCache: Map<string, boolean> = new Map();

  async isEndpointSupportedLocally(
    endpoint: string,
    backendUrl: string | null,
  ): Promise<boolean> {
    if (!backendUrl) {
      return false;
    }

    const cached = this.localCache.get(endpoint);
    if (cached !== undefined) {
      return cached;
    }

    const available = await resolveEndpointEnabled(endpoint);
    this.localCache.set(endpoint, available);
    return available;
  }

  clearCache() {
    this.localCache.clear();
  }

  async preloadEndpoints(
    endpoints: string[],
    backendUrl: string | null,
  ): Promise<void> {
    if (!backendUrl || endpoints.length === 0) {
      return;
    }
    await Promise.all(
      endpoints.map((ep) => this.isEndpointSupportedLocally(ep, backendUrl)),
    );
  }
}

export const endpointAvailabilityService = new EndpointAvailabilityService();
