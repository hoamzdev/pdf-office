import { useCallback, useState } from "react";
import { useFilesPage } from "@editor/contexts/FilesPageContext";

/** Refresh cached recent files and mounted disk directories. */
export function useLibraryRefresh(): {
  refreshing: boolean;
  refresh: () => Promise<void>;
} {
  const { refresh, bumpDiskRevision } = useFilesPage();
  const [refreshing, setRefreshing] = useState(false);
  const run = useCallback(async () => {
    setRefreshing(true);
    try {
      bumpDiskRevision();
      await refresh();
    } finally {
      setRefreshing(false);
    }
  }, [refresh, bumpDiskRevision]);
  return { refreshing, refresh: run };
}
