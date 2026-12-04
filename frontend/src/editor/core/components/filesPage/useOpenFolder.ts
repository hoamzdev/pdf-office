import { useFilesPage } from "@editor/contexts/FilesPageContext";
import type { FolderId } from "@editor/types/folder";

/** Opens the local file browser at this folder; the URL drives selection and browser history. */
export function useOpenFolder(): (id: FolderId | null) => void {
  return useFilesPage().openFolder;
}
