import { authService } from "@editor/services/authService";

/**
 * Desktop (Tauri) implementation of the @editor/auth/session seam.
 *
 * Delegates to authService, which manages the JWT in the Tauri secure store
 * (with a localStorage fallback) and validates/caches it.
 */
export async function getAccessToken(): Promise<string | null> {
  return authService.getAuthToken();
}
