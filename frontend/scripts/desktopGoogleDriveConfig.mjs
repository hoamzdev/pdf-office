/** @param {Record<string, string | undefined>} env */
export function validateDesktopGoogleDriveConfig(env) {
  const clientId = env.VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_ID?.trim();
  const clientSecret = env.VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_SECRET?.trim();
  if (!clientId || !clientId.endsWith(".apps.googleusercontent.com") || !clientSecret) {
    throw new Error(
      "Desktop Google Drive is not configured. Set VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_ID and VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_SECRET in .env.desktop.local or GitHub Actions secrets, then rebuild the app.",
    );
  }
}
