import type { IconName } from "@editor/ui/Icon";
import type { FileId } from "@editor/types/file";
import type { HVHFileStub } from "@editor/types/fileContext";

export type SaveOutcome = "saved" | "cancelled" | "failed";

export interface SaveMenuItem {
  key: string;
  label: string;
  description?: string;
  icon: IconName;
  onClick: () => void;
}

/**
 * A place Save can write a file back to, such as a cloud drive. Files no target
 * handles save the built-in way: to their disk path if they have one, else a
 * download.
 */
export interface SaveTarget {
  id: string;
  handles: (stub: HVHFileStub) => boolean;
  /** True when this version is not saved to the target yet. */
  isUnsaved: (stub: HVHFileStub) => boolean;
  /** What Save does for this file, e.g. "Update Report.pdf in OneDrive". */
  saveLabel: (stub: HVHFileStub) => string;
  /** Label for several files, e.g. "Save all to OneDrive". */
  saveAllLabel: () => string;
  statusLabel: (unsaved: boolean) => string;
  icon: IconName;
  /** "fallback" hands the file back to the built-in save, e.g. a download. */
  save: (
    stub: HVHFileStub,
    file: File,
  ) => Promise<SaveOutcome | "fallback">;
  /** Other destinations this target offers for one file. */
  menuItems?: (
    stub: HVHFileStub,
    file: () => Promise<File | undefined>,
  ) => SaveMenuItem[];
  /** The file being saved right now, if any. */
  saving?: FileId | null;
}

export function sharedSaveTarget(
  stubs: HVHFileStub[],
  targetFor: (stub: HVHFileStub) => SaveTarget | undefined,
): SaveTarget | undefined {
  const first = stubs.length > 0 ? targetFor(stubs[0]) : undefined;
  return first && stubs.every((stub) => targetFor(stub) === first)
    ? first
    : undefined;
}

export function saveTargetLabel(
  target: SaveTarget,
  stubs: HVHFileStub[],
): string {
  return stubs.length > 1 ? target.saveAllLabel() : target.saveLabel(stubs[0]);
}
