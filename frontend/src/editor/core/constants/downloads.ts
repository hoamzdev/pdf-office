// Centralized download URLs for HVH PDF desktop installers
export const DOWNLOAD_URLS = {
  WINDOWS: "https://files.hvhpdf.com/win-installer.exe",
  WINDOWS_ARM64: "https://files.hvhpdf.com/win-arm64-installer.exe",
  MAC: "https://files.hvhpdf.com/mac-installer.dmg",
  LINUX_DEB: "https://files.hvhpdf.com/linux-installer.deb",
  LINUX_RPM: "https://files.hvhpdf.com/linux-installer.rpm",
  LINUX_APPIMAGE: "https://files.hvhpdf.com/linux-installer.AppImage",
  LINUX_DOCS: "https://docs.hvhpdf.com/Installation/Unix%20Installation/",
} as const;

export const DOWNLOAD_BASE_URL = "https://files.hvhpdf.com/";
