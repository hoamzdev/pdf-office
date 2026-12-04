/** Materializes files opened through sharing or other existing server references. */

import apiClient from "@editor/services/apiClient";
import { fileStorage } from "@editor/services/fileStorage";
import { alert } from "@editor/components/toast";
import i18n from "i18next";
import { HVHFileStub, HVHFile } from "@editor/types/fileContext";
import { FileId } from "@editor/types/fileContext";
import { importShareBundle } from "@editor/services/shareBundleImportService";
import {
  isZipBundle,
  loadShareBundleEntries,
  parseContentDispositionFilename,
} from "@editor/services/shareBundleUtils";

/**
 * Download bytes for any server-only stubs (id starts with "server-") and
 * ingest them into IDB. Returns local stubs for every current file produced
 * by the inputs, plus the number of source stubs that materialized. Local
 * stubs are passed through untouched.
 *
 * Pass `addFiles` (from FileContext.addFilesWithOptions) and
 * `updateStub` (from FileContext.updateHVHFileStub) so this util
 * stays React-free; the caller provides the wiring.
 */
export interface MaterializedServerStubsResult {
  stubs: HVHFileStub[];
  successfulSourceCount: number;
}

export async function materializeServerStubs(
  stubs: HVHFileStub[],
  helpers: {
    addFiles: (
      files: File[],
      options: {
        selectFiles: boolean;
        autoUnzip: boolean;
        skipAutoUnzip: boolean;
        allowDuplicates: boolean;
        skipUploadTracking?: boolean;
      },
    ) => Promise<HVHFile[]>;
    updateStub: (id: FileId, updates: Partial<HVHFileStub>) => void;
  },
): Promise<MaterializedServerStubsResult> {
  const out: HVHFileStub[] = [];
  let successfulSourceCount = 0;
  // Collect per-stub failures so we can surface ONE summarized toast at the
  // end instead of N popups (or worse, silently dropping files from the grid
  // with zero user signal as the previous code did).
  const failed: { name: string; status?: number }[] = [];
  for (const stub of stubs) {
    const isServerStub =
      typeof stub.id === "string" &&
      stub.id.startsWith("server-") &&
      typeof stub.remoteStorageId === "number";
    const isSharedStub =
      typeof stub.id === "string" &&
      stub.id.startsWith("shared-") &&
      typeof stub.remoteShareToken === "string";
    if (!isServerStub && !isSharedStub) {
      out.push(stub);
      successfulSourceCount += 1;
      continue;
    }
    try {
      const downloadUrl = isSharedStub
        ? `/api/v1/storage/share-links/${stub.remoteShareToken}`
        : `/api/v1/storage/files/${stub.remoteStorageId}/download`;
      const response = await apiClient.get(downloadUrl, {
        responseType: "blob",
        suppressErrorToast: true,
        skipAuthRedirect: true,
      });
      const rawHeaders = (response.headers ?? {}) as Record<string, unknown> & {
        get?: (name: string) => string | null;
      };
      const readHeader = (name: string): string => {
        if (typeof rawHeaders.get === "function") {
          return rawHeaders.get(name) ?? "";
        }
        const lower = rawHeaders[name];
        const upper =
          rawHeaders[
            name.replace(/(^|-)([a-z])/g, (_, p1, p2) => p1 + p2.toUpperCase())
          ];
        return (
          (typeof lower === "string" && lower) ||
          (typeof upper === "string" && upper) ||
          ""
        );
      };
      const contentType = readHeader("content-type");
      const disposition = readHeader("content-disposition");
      const filename =
        parseContentDispositionFilename(disposition) || stub.name;
      const blob = response.data as Blob;

      // Server bundle: extract latest file(s) inside.
      const bundle = isZipBundle(contentType, filename)
        ? await loadShareBundleEntries(blob).catch(() => null)
        : null;
      const remoteUpdates = {
        // The ingest above made a new local file, which starts in no folder. Without
        // carrying membership across, materialising a file to open it moves it to the
        // library root - the copy is the file as far as the library is concerned.
        folderId: stub.folderId ?? null,
        remoteStorageId: stub.remoteStorageId,
        remoteStorageUpdatedAt: stub.remoteStorageUpdatedAt,
        remoteOwnerUsername: stub.remoteOwnerUsername,
        remoteOwnedByCurrentUser: stub.remoteOwnedByCurrentUser,
        remoteAccessRole: stub.remoteAccessRole,
        remoteSharedViaLink: isSharedStub ? true : false,
        remoteHasShareLinks: stub.remoteHasShareLinks,
        remoteShareToken: isSharedStub ? stub.remoteShareToken : undefined,
      };

      if (bundle) {
        const currentFiles = await importShareBundle(
          bundle,
          {
            addFiles: (files) =>
              helpers.addFiles(files, {
                selectFiles: false,
                autoUnzip: false,
                skipAutoUnzip: true,
                allowDuplicates: true,
                skipUploadTracking: true,
              }),
            updateStub: helpers.updateStub,
          },
          remoteUpdates,
        );
        if (currentFiles.length === 0) continue;
        for (const { file, updates } of currentFiles) {
          out.push({
            ...stub,
            id: file.fileId,
            name: file.name,
            type: file.type,
            size: file.size,
            lastModified: file.lastModified,
            quickKey: file.quickKey,
            ...updates,
          });
        }
      } else {
        const ingested = await helpers.addFiles(
          [new File([blob], filename, { type: contentType || blob.type })],
          {
            selectFiles: false,
            autoUnzip: false,
            skipAutoUnzip: true,
            allowDuplicates: true,
            skipUploadTracking: true,
          },
        );
        if (ingested.length === 0) continue;
        const primary = ingested[ingested.length - 1];
        const newId = primary.fileId;
        helpers.updateStub(newId, remoteUpdates);
        await fileStorage.updateFileMetadata(newId, remoteUpdates);
        out.push({
          ...stub,
          ...remoteUpdates,
          id: newId,
          name: primary.name,
          type: primary.type,
          size: primary.size,
          lastModified: primary.lastModified,
          quickKey: primary.quickKey,
          originalFileId: newId,
        });
      }
      successfulSourceCount += 1;
    } catch (err) {
      console.warn("[fileSyncService] failed to materialize server stub", err);
      const status = (err as { response?: { status?: number } })?.response
        ?.status;
      failed.push({ name: stub.name, status });
    }
  }
  if (failed.length > 0) {
    // Single summarized toast - far less noisy than per-stub alerts but
    // still surfaces what would otherwise be a silent drop from the grid.
    const first = failed[0];
    let bodyText: string;
    if (failed.length > 1) {
      bodyText = i18n.t(
        "fileSync.openFailed.multiple",
        `Couldn't open {{count}} files including "{{name}}".`,
        {
          count: failed.length,
          name: first.name,
          defaultValue_one: `Couldn't open {{count}} file including "{{name}}".`,
        },
      );
    } else if (first.status) {
      bodyText = i18n.t(
        "fileSync.openFailed.singleWithStatus",
        `Couldn't open "{{name}}" (HTTP {{status}}).`,
        {
          name: first.name,
          status: first.status,
        },
      );
    } else {
      bodyText = i18n.t(
        "fileSync.openFailed.single",
        `Couldn't open "{{name}}".`,
        { name: first.name },
      );
    }
    alert({
      alertType: "warning",
      title: i18n.t(
        "fileSync.openFailed.title",
        "Some files couldn't be opened",
      ),
      body: bodyText,
      privateBody: true,
      expandable: false,
      durationMs: 5000,
    });
  }
  return { stubs: out, successfulSourceCount };
}
