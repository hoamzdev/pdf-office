import { test } from "node:test";
import assert from "node:assert/strict";
import { validateDesktopGoogleDriveConfig } from "./desktopGoogleDriveConfig.mjs";

const valid = {
  VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_ID: "desktop.apps.googleusercontent.com",
  VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_SECRET: "test-secret",
};
test("accepts a configured desktop build", () => {
  assert.doesNotThrow(() => validateDesktopGoogleDriveConfig(valid));
});
test("rejects missing or blank desktop settings before bundling", () => {
  for (const key of Object.keys(valid)) {
    for (const value of [undefined, "", "   "]) {
      assert.throws(() => validateDesktopGoogleDriveConfig({ ...valid, [key]: value }), /Desktop Google Drive is not configured/);
    }
  }
});
test("rejects malformed client IDs without exposing credentials", () => {
  assert.throws(() => validateDesktopGoogleDriveConfig({ ...valid, VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_ID: "invalid" }), error => {
    assert.equal(error.message.includes(valid.VITE_GOOGLE_DRIVE_DESKTOP_CLIENT_SECRET), false);
    return true;
  });
});
