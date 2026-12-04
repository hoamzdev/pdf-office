import { ReactNode, useCallback, useEffect, useRef, useState } from "react";
import { AppProviders as ProprietaryAppProviders } from "@editor-proprietary/components/AppProviders";
import { DesktopConfigSync } from "@editor/components/DesktopConfigSync";
import { DesktopQueryCacheReset } from "@editor/components/DesktopQueryCacheReset";
import { SaveShortcutListener } from "@editor/components/SaveShortcutListener";
import { DiskConflictHost } from "@editor/components/shared/DiskConflictHost";
import { DesktopOnboardingModal } from "@editor/components/DesktopOnboardingModal";
import { SignInModal } from "@editor/components/SignInModal";
import { DesktopAccessGate } from "@editor/components/DesktopAccessGate";
import { OPEN_SIGN_IN_EVENT } from "@editor/constants/signInEvents";
import { ToolActionsContext } from "@editor/contexts/ToolActionsContext";
import { useFirstLaunchCheck } from "@editor/hooks/useFirstLaunchCheck";
import { useBackendInitializer } from "@editor/hooks/useBackendInitializer";
import {
  connectionModeService,
  JWT_EXPIRED_PROMPTED_KEY,
  type ConnectionConfig,
  type ConnectionMode,
} from "@editor/services/connectionModeService";
import { tauriBackendService } from "@editor/services/tauriBackendService";
import { selfHostedServerMonitor } from "@editor/services/selfHostedServerMonitor";
import { authService } from "@editor/services/authService";
import { getCurrentWindow } from "@tauri-apps/api/window";
import { isTauri } from "@tauri-apps/api/core";
import UpdateModal from "@editor-core/components/shared/UpdateModal";
import { useDesktopUpdatePopup } from "@editor/hooks/useDesktopUpdatePopup";
import { useLocalProcessingOnly } from "@editor/hooks/useLocalProcessingOnly";

/**
 * Desktop application providers
 * Wraps proprietary providers and adds desktop-specific configuration
 * - Shows setup wizard on first launch
 */
export function AppProviders({ children }: { children: ReactNode }) {
  const localOnly = useLocalProcessingOnly();
  const { isFirstLaunch, setupComplete } = useFirstLaunchCheck();
  const updatePopup = useDesktopUpdatePopup();
  const [connectionMode, setConnectionMode] = useState<ConnectionMode | null>(
    null,
  );
  const [authChecked, setAuthChecked] = useState(false);
  const [pendingSignIn, setPendingSignIn] = useState(false);
  // Prevent first-launch setup from running twice when connectionMode state update re-triggers the effect
  const firstLaunchInitiated = useRef(false);
  // Key incremented on every connection mode change after initial load — forces provider
  // tree to remount without a full page reload (avoids Windows WebView2 freeze on window.location.reload()).
  const [appKey, setAppKey] = useState(0);
  const hasLoadedInitialMode = useRef(false);
  // The mode the current appKey reflects. A same-mode notify (e.g. "continue without
  // signing in" re-selecting local while already local) must not remount the provider
  // tree - that resets DesktopOnboardingModal mid-flow and re-shows the welcome slide.
  const lastAppliedMode = useRef<ConnectionMode | null>(null);

  const initializeConnectionMode = useCallback((config: ConnectionConfig) => {
    if (hasLoadedInitialMode.current) return;
    setConnectionMode(config.mode);
    lastAppliedMode.current = config.mode;
    hasLoadedInitialMode.current = true;
  }, []);

  // Files dropped outside a dropzone must never navigate the webview to the
  // file (Linux WebKit renders the PDF fullscreen and orphans the app UI).
  // Dropzone-level handlers run before these window-level listeners, so
  // in-app drag & drop is unaffected.
  useEffect(() => {
    const preventNavigation = (e: DragEvent) => e.preventDefault();
    window.addEventListener("dragover", preventNavigation);
    window.addEventListener("drop", preventNavigation);
    return () => {
      window.removeEventListener("dragover", preventNavigation);
      window.removeEventListener("drop", preventNavigation);
    };
  }, []);

  // Load connection mode on mount and subscribe to future changes
  useEffect(() => {
    void connectionModeService
      .getCurrentConfig()
      .then(initializeConnectionMode)
      .catch(() => setAuthChecked(true));

    const unsub = connectionModeService.subscribeToModeChanges((config) => {
      setConnectionMode(config.mode);
      // Remount the SaaS provider tree when transitioning between saas/local modes so
      // Supabase client state is reset without a full page reload (avoids the Windows
      // WebView2 freeze that window.location.reload() causes during an OAuth flow).
      // Switching TO selfhosted skips the remount — self-hosted mode doesn't use the
      // SaaS providers and remounting mid-wizard resets authChecked, navigating away.
      // Switching FROM selfhosted TO saas DOES trigger a remount (mode !== 'selfhosted')
      // which is intentional — the SaaS provider tree needs fresh state after login.
      // Only on a real transition: a same-mode notify has nothing to reset, and
      // remounting would tear down an in-flight modal (e.g. onboarding sign-in).
      const modeChanged = lastAppliedMode.current !== config.mode;
      lastAppliedMode.current = config.mode;
      if (
        hasLoadedInitialMode.current &&
        modeChanged &&
        config.mode !== "selfhosted"
      ) {
        setAppKey((k) => k + 1);
      }
      hasLoadedInitialMode.current = true;
    });
    return unsub;
  }, [initializeConnectionMode]);

  useEffect(() => {
    // Wait until connection mode is loaded before checking auth
    if (connectionMode === null) return;

    if (!isFirstLaunch && setupComplete) {
      if (connectionMode === "local") {
        setAuthChecked(true);
      } else {
        authService
          .isAuthenticated()
          .then(async (isAuth) => {
            if (!isAuth) {
              const cfg = await connectionModeService
                .getCurrentConfig()
                .catch(() => null);
              if (cfg && !cfg.lock_connection_mode && !cfg.require_sign_in) {
                // JWT expired — fall back to local so local tools still work.
                await connectionModeService
                  .switchToLocal()
                  .catch(console.error);
                setConnectionMode("local");
                // Show sign-in modal once per expiry cycle. If the user dismisses
                // without signing in the flag stays set and we won't prompt again
                // until they successfully sign in (which clears the flag).
                if (!localStorage.getItem(JWT_EXPIRED_PROMPTED_KEY)) {
                  localStorage.setItem(JWT_EXPIRED_PROMPTED_KEY, "true");
                  setPendingSignIn(true);
                }
              }
              // Locked deployments stay in their configured mode — user can sign in
              // via Settings when they're ready.
            }
          })
          .catch(async () => {
            const cfg = await connectionModeService
              .getCurrentConfig()
              .catch(() => null);
            if (cfg && !cfg.lock_connection_mode && !cfg.require_sign_in) {
              await connectionModeService.switchToLocal().catch(console.error);
              setConnectionMode("local");
              if (!localStorage.getItem(JWT_EXPIRED_PROMPTED_KEY)) {
                localStorage.setItem(JWT_EXPIRED_PROMPTED_KEY, "true");
                setPendingSignIn(true);
              }
            }
          })
          .finally(() => setAuthChecked(true));
      }
    } else if (isFirstLaunch && !setupComplete) {
      // Guard against re-running when setConnectionMode triggers this effect.
      if (firstLaunchInitiated.current) return;
      firstLaunchInitiated.current = true;
      connectionModeService
        .getCurrentConfig()
        .then(async (cfg) => {
          if (
            cfg.require_sign_in ||
            (cfg.lock_connection_mode && cfg.server_config?.url)
          ) {
            setConnectionMode(cfg.mode);
          } else {
            // Normal first launch — auto-enter local mode.
            // The onboarding carousel + sign-in slide will be shown inside the main app.
            await connectionModeService.switchToLocal();
            void tauriBackendService.startBackend().catch(console.error);
            setConnectionMode("local");
          }
        })
        .catch(console.error)
        .finally(() => setAuthChecked(true));
    }
  }, [isFirstLaunch, setupComplete, connectionMode]);

  // Initialize backend health monitoring for self-hosted mode
  useEffect(() => {
    if (connectionMode !== "selfhosted") {
      // Stop the monitor whenever we leave selfhosted mode so the dot resets.
      selfHostedServerMonitor.stop();
      return;
    }
    if (setupComplete && !isFirstLaunch) {
      connectionModeService.getServerConfig().then((cfg) => {
        if (cfg?.url) {
          selfHostedServerMonitor.start(cfg.url);
        }
      });
    }
    return () => {
      selfHostedServerMonitor.stop();
    };
  }, [setupComplete, isFirstLaunch, connectionMode]);

  // Initialize monitoring for bundled backend (already started in Rust)
  // This sets up port detection and health checks
  const shouldMonitorBackend =
    setupComplete && !isFirstLaunch && (connectionMode === "local" || localOnly);
  useBackendInitializer(shouldMonitorBackend);

  // Dispatch sign-in modal after authChecked so SignInModal's listener is registered.
  // (Child effects run before parent effects, so this fires after SignInModal mounts.)
  // detail.locked is always false here: setPendingSignIn(true) is only called inside
  // `if (!cfg?.lock_connection_mode)` branches above, so locked deployments never set
  // pendingSignIn and therefore never reach this dispatch.
  useEffect(() => {
    if (!authChecked || !pendingSignIn) return;
    window.dispatchEvent(
      new CustomEvent(OPEN_SIGN_IN_EVENT, { detail: { locked: false } }),
    );
    setPendingSignIn(false);
  }, [authChecked, pendingSignIn]);

  useEffect(() => {
    if (!authChecked) {
      return;
    }

    if (!isTauri()) {
      return;
    }

    const currentWindow = getCurrentWindow();
    currentWindow
      .show()
      .then(() => currentWindow.unminimize().catch(() => {}))
      .then(() => currentWindow.setFocus().catch(() => {}))
      .then(() => currentWindow.requestUserAttention(1).catch(() => {}))
      .catch(() => {});
  }, [authChecked]);

  // Desktop auto-update popup (shown on startup if update available)
  const { state: popupState, actions: popupActions } = updatePopup;
  const updatePopupModal = popupState.updateSummary && (
    <UpdateModal
      opened={popupState.showModal}
      onClose={popupActions.dismissModal}
      onRemindLater={popupActions.remindLater}
      currentVersion={popupState.currentVersion}
      updateSummary={popupState.updateSummary}
      machineInfo={{
        machineType: navigator.platform?.toLowerCase().includes("mac")
          ? "Client-mac"
          : navigator.platform?.toLowerCase().includes("linux")
            ? "Client-unix"
            : "Client-win",
        activeSecurity: false,
        licenseType: "NORMAL",
      }}
      desktopInstall={
        popupState.tauriInstallReady
          ? {
              state: popupState.state,
              progress: popupState.progress,
              errorMessage: popupState.errorMessage,
              canInstall: popupState.canInstall,
              actions: popupActions,
            }
          : undefined
      }
    />
  );

  if (!authChecked) {
    return (
      <ProprietaryAppProviders>
        {/* Also here: the auth check below switches mode pre-authChecked. */}
        <DesktopQueryCacheReset />
        {/* The title-bar strip (window controls) comes from AppFrame, which wraps
            this loading branch too; here we just fill the space below it. */}
        <div style={{ height: "100%" }} />
        {updatePopupModal}
      </ProprietaryAppProviders>
    );
  }

  // Normal app flow
  return (
    <ProprietaryAppProviders>
      <ToolActionsContext.Provider
        value={{
          onEndpointUnavailableClick: () =>
            window.dispatchEvent(new CustomEvent(OPEN_SIGN_IN_EVENT)),
        }}
      >
        <DesktopQueryCacheReset />
        <DesktopAccessGate onConfigLoaded={initializeConnectionMode}>
          <div key={appKey} style={{ display: "contents" }}>
            <DesktopConfigSync />
            <SaveShortcutListener />
            <DiskConflictHost />
            {children}
            {/* Desktop onboarding modal: welcome slide → sign-in slide, shown once on first launch */}
            <DesktopOnboardingModal />
            {/* Global sign-in modal, opened via hvh:open-sign-in event */}
            <SignInModal />
            {/* Desktop auto-update popup */}
            {updatePopupModal}
          </div>
        </DesktopAccessGate>
      </ToolActionsContext.Provider>
    </ProprietaryAppProviders>
  );
}
