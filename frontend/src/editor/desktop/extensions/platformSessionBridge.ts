import { connectionModeService } from "@editor/services/connectionModeService";
import { authService } from "@editor/services/authService";
import type { PlatformSessionUser } from "@editor-proprietary/extensions/platformSessionBridge";

export async function isDesktopSaaSAuthMode(): Promise<boolean> {
  return false;
}

export async function shouldCallBackendLogout(): Promise<boolean> {
  return true;
}

/**
 * Supabase JWT payload claims we care about. Desktop knows it issues
 * Supabase-shaped tokens, so it can read them with proper types here -
 * proprietary's auth client never needs to learn about user_metadata.
 */
interface SupabaseJwtClaims {
  email?: string;
  user_metadata?: {
    full_name?: string;
    name?: string;
  };
  is_anonymous?: boolean;
}

/**
 * Decode the payload section of a JWT for display purposes only.
 *
 * SECURITY: this does NOT verify the signature. The returned claims are
 * untrusted - never use them for authorisation decisions. The Supabase
 * server validates the signature on every API call; this decoder exists
 * solely to render the user's name/email in the UI before that
 * server-validated state lands.
 */
function decodeSupabaseJwt(token: string): SupabaseJwtClaims | null {
  const parts = token.split(".");
  if (parts.length < 2) return null;
  try {
    const base64 = parts[1]
      .replace(/-/g, "+")
      .replace(/_/g, "/")
      .padEnd(Math.ceil(parts[1].length / 4) * 4, "=");
    return JSON.parse(atob(base64)) as SupabaseJwtClaims;
  } catch {
    return null;
  }
}

export async function getPlatformSessionUser(): Promise<PlatformSessionUser | null> {
  // Preferred source: the Tauri-cached user_info written at login time.
  let cachedUser: { username: string; email: string | undefined } | null = null;
  try {
    const userInfo = await authService.getUserInfo();
    if (userInfo) {
      cachedUser = {
        username: userInfo.username,
        email: userInfo.email,
      };
    }
  } catch {
    /* fall through to JWT decode */
  }

  // Fallback: decode the JWT itself. The cache can lag (the
  // jwt-available event fires before save_user_info in OAuth login) or be
  // missing entirely (older tokens minted before user_info caching was
  // wired up). The token always carries enough to identify the account.
  let jwtClaims: SupabaseJwtClaims | null = null;
  const token =
    typeof window !== "undefined"
      ? window.localStorage.getItem("hvh_jwt")
      : null;
  if (token) {
    jwtClaims = decodeSupabaseJwt(token);
  }

  if (!cachedUser && !jwtClaims) {
    return null;
  }

  const email = cachedUser?.email || jwtClaims?.email;
  const metadata = jwtClaims?.user_metadata;
  const username =
    cachedUser?.username ||
    metadata?.full_name ||
    metadata?.name ||
    email ||
    "";

  return {
    username,
    email,
    is_anonymous: jwtClaims?.is_anonymous === true,
  };
}

/** Keeps a verified, unexpired session usable when a refresh fails temporarily. */
export async function refreshPlatformSession(): Promise<boolean> {
  try {
    const mode = await connectionModeService.getCurrentMode();
    if (mode !== "selfhosted") {
      return false;
    }
    const serverConfig = await connectionModeService.getServerConfig();
    if (!serverConfig) {
      return false;
    }
    const refreshed = await authService.refreshToken(serverConfig.url);
    if (refreshed) return true;
    const token = await authService.getAuthToken();
    return (
      !!token &&
      !authService.isTokenExpiringSoon(token, 0) &&
      (await authService.hasManagedSession())
    );
  } catch {
    return false;
  }
}

/**
 * Save token to platform-specific secure storage (Tauri store + localStorage)
 * Called after token refresh to ensure token is synced across all storage locations
 */
export async function savePlatformToken(token: string): Promise<void> {
  try {
    await authService.saveToken(token);
  } catch (error) {
    console.error("[PlatformBridge] Failed to save token:", error);
    throw error;
  }
}
