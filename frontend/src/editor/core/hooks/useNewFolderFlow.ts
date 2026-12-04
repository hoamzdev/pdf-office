import { useCallback } from "react";
import { useTranslation } from "react-i18next";
import { useNavigate } from "react-router-dom";
import { useFolders } from "@editor/contexts/FolderContext";
import { useFilesPage } from "@editor/contexts/FilesPageContext";
import {
  canPickDirectory,
  pickDirectory,
} from "@editor/services/directoryPicker";
import { folderKind } from "@editor/types/folder";

/**
 * Mounts and opens picked directories; otherwise opens the creation dialog.
 * Reports picker and mount failures through FolderContext.
 */
export function useNewFolderFlow() {
  const { t } = useTranslation();
  const folders = useFolders();
  const { currentTab, openNewFolderDialog } = useFilesPage();
  const navigate = useNavigate();
  const currentFolder = folders.currentFolderId
    ? folders.foldersById.get(folders.currentFolderId)
    : undefined;
  const createFolderHereBlockedReason =
    currentFolder && folderKind(currentFolder) === "server"
      ? t("filesPage.localFoldersOnly", "Choose a local folder.")
      : currentTab !== "all"
        ? t(
            "filesPage.newFolderTabUnavailable",
            "Open a local folder to create subfolders.",
          )
        : null;

  const addLocalFolder = useCallback(async () => {
    try {
      const picked = await pickDirectory();
      if (!picked) return;
      const record = await folders.mountLocalFolder(picked.path, picked.name);
      // The URL owns folder selection; updating folder state first races navigation.
      navigate(`/files/${record.id}`);
    } catch (err) {
      folders.setError(
        err instanceof Error
          ? t("filesPage.error.addFolderFailedDetail", {
              message: err.message,
              defaultValue: `Could not add the folder: ${err.message}`,
            })
          : t("filesPage.error.addFolderFailed", "Could not add the folder."),
      );
    }
  }, [folders, navigate, t]);

  const createFolderHere = useCallback(() => {
    if (createFolderHereBlockedReason !== null) return;
    if (folders.currentFolderId !== null) {
      openNewFolderDialog(folders.currentFolderId);
      return;
    }
    if (canPickDirectory) {
      void addLocalFolder();
      return;
    }
    openNewFolderDialog(null, "virtual");
  }, [
    addLocalFolder,
    createFolderHereBlockedReason,
    folders.currentFolderId,
    openNewFolderDialog,
  ]);

  return {
    addLocalFolder,
    createFolderHere,
    createFolderHereBlockedReason,
  };
}
