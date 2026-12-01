import apiClient from "@editor/services/apiClient";

export interface ToolRecommendationDto {
  toolKey: string;
  score: number;
}

const BASE_PATH = "/api/v1/proprietary/ui-data/tool-recommendations";

// Once the route has answered, a 404 is more likely a proxy hiccup mid-deploy
// than the API vanishing, so it takes a few before we write it off. A build
// without the API 404s from the very first call, and that one is conclusive.
const MISSING_ROUTE_STRIKES = 3;

let backendUnavailable = false;
let everAnswered = false;
let consecutiveNotFound = 0;

export function resetToolRecommendationsAvailabilityForTests(): void {
  backendUnavailable = false;
  everAnswered = false;
  consecutiveNotFound = 0;
}

function noteFailure(error: unknown): void {
  const status = (error as { response?: { status?: number } })?.response
    ?.status;
  if (status === 501) {
    // The install records no usage, or has no signed-in user to rank for.
    backendUnavailable = true;
    return;
  }
  if (status === 404) {
    consecutiveNotFound += 1;
    if (!everAnswered || consecutiveNotFound >= MISSING_ROUTE_STRIKES) {
      backendUnavailable = true;
    }
    return;
  }
  consecutiveNotFound = 0;
}

function noteSuccess(): void {
  everAnswered = true;
  consecutiveNotFound = 0;
}

/**
 * Ranked tools for the current context, or null when the backend cannot serve
 * them (core-only build, login disabled, usage tracking off, network failure)
 * so callers fall back to the static recommended list.
 */
export async function fetchToolRecommendations(
  _currentTool: string | null,
  _limit = 6,
): Promise<ToolRecommendationDto[] | null> {
  // Local pdf_tools backend does not expose tool-recommendations; fall back to static recommendations.
  return null;
}

export async function recordToolUsage(
  _toolKey: string,
  _priorChains: string[][] = [],
): Promise<void> {
  // No-op for local pdf_tools backend.
}
