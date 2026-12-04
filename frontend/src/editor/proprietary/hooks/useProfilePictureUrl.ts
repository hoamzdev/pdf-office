import { useAuth } from "@editor/auth/UseSession";

/**
 * Proprietary override of the core stub: exposes the signed-in user's
 * profile picture URL (for example, from Google OAuth) when available.
 */
export function useProfilePictureUrl(): string | null {
  const { user, loading } = useAuth();
  if (loading || !user || user.is_anonymous) return null;
  return user.avatarUrl ?? null;
}

/** Whether the current user's initial picture lookup is still pending. */
export function useProfilePictureLoading(): boolean {
  const { loading } = useAuth();
  return loading;
}
