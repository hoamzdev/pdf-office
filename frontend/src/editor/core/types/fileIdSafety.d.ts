/**
 * Type safety declarations to prevent file.name/UUID confusion
 */

import { FileId, HVHFile } from "@editor/types/fileContext";

declare global {
  namespace FileIdSafety {
    // Mark functions that should never accept file.name as parameters
    type SafeFileIdFunction<T extends (...args: never[]) => unknown> =
      T extends (...args: infer P) => infer _R
        ? P extends readonly [string, ...unknown[]]
          ? never // Reject string parameters in first position for FileId functions
          : T
        : T;

    // Mark functions that should only accept HVHFile, not regular File
    type HVHFileOnlyFunction<T extends (...args: never[]) => unknown> =
      T extends (...args: infer P) => infer _R
        ? P extends readonly [File, ...unknown[]]
          ? never // Reject File parameters in first position for HVHFile functions
          : T
        : T;

    // Utility type to enforce HVHFile usage
    type RequireHVHFile<T> = T extends File ? HVHFile : T;
  }

  // Extend Window interface for debugging
  interface Window {
    __FILE_ID_DEBUG?: boolean;
  }
}

// Augment FileContext types to prevent bypassing HVHFile
declare module "../contexts/FileContext" {
  export interface StrictFileContextActions {
    pinFile: (file: HVHFile) => void; // Must be HVHFile
    unpinFile: (file: HVHFile) => void; // Must be HVHFile
    addFiles: (
      files: File[],
      options?: { insertAfterPageId?: string },
    ) => Promise<HVHFile[]>; // Returns HVHFile
    consumeFiles: (
      inputFileIds: FileId[],
      outputFiles: File[],
    ) => Promise<HVHFile[]>; // Returns HVHFile
  }

  export interface StrictFileContextSelectors {
    getFile: (id: FileId) => HVHFile | undefined; // Returns HVHFile
    getFiles: (ids?: FileId[]) => HVHFile[]; // Returns HVHFile[]
    isFilePinned: (file: HVHFile) => boolean; // Must be HVHFile
  }
}

export {};
