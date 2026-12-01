import { useEffect } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { connectionModeService } from "@editor/services/connectionModeService";
import { selfHostedServerMonitor } from "@editor/services/selfHostedServerMonitor";
import { forgetServerFontList } from "@editor/tools/pdfTextEditor/util/serverFonts";

/**
 * Drops cached responses when the backend behind them changes.
 */
export function DesktopQueryCacheReset() {
  const queryClient = useQueryClient();

  useEffect(() => {
    const reset = () => {
      forgetServerFontList();
      void queryClient.resetQueries();
    };
    const unsubscribeMode = connectionModeService.subscribeToModeChanges(() => {
      reset();
    });

    // idle/checking say nothing about reachability — treating them as "not
    // offline" would reset on offline→checking and then skip the real recovery.
    let wasOffline: boolean | null = null;
    const unsubscribeServer = selfHostedServerMonitor.subscribe(
      ({ status }) => {
        if (status !== "online" && status !== "offline") return;
        const isOffline = status === "offline";
        if (wasOffline !== null && wasOffline !== isOffline) reset();
        wasOffline = isOffline;
      },
    );

    return () => {
      unsubscribeMode();
      unsubscribeServer();
    };
  }, [queryClient]);

  return null;
}
