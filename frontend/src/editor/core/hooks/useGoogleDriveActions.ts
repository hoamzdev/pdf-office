import { useEffect, useRef, useState } from "react";
import { useTranslation } from "react-i18next";
import { alert } from "@editor/components/toast";
import { useLocalProcessingOnly } from "@editor/hooks/useLocalProcessingOnly";
import {
  authorizeGoogleDrive,
  disconnectGoogleDrive,
  downloadGoogleDriveFile,
  googleDriveConfigured,
  googleDriveSupported,
  googleDriveNeedsBrowserPreparation,
  selectGoogleDriveFiles,
  prepareGoogleDrive,
  uploadGoogleDriveFile,
} from "@editor/services/googleDriveService";

export function useGoogleDriveActions() {
  const { t } = useTranslation();
  const localOnly = useLocalProcessingOnly();
  const supported = googleDriveSupported() && !localOnly;
  const configured = googleDriveConfigured();
  const [ready, setReady] = useState(!googleDriveNeedsBrowserPreparation);
  const [busy, setBusy] = useState(false);
  const running = useRef(false);

  useEffect(() => {
    if (!supported || !configured) return;
    let alive = true;
    void prepareGoogleDrive()
      .then(() => {
        if (alive) setReady(true);
      })
      .catch(() => {});
    return () => {
      alive = false;
    };
  }, [supported, configured]);

  const run = async (action: () => Promise<void>) => {
    if (running.current || !supported) return;
    running.current = true;
    setBusy(true);
    try {
      if (!ready) {
        await prepareGoogleDrive();
        setReady(true);
        // Loading a script can consume the click's popup permission.
        alert({
          title: "Google Drive",
          body: t(
            "googleDrive.ready",
            "Google Drive đã sẵn sàng. Nhấn lại thao tác để tiếp tục.",
          ),
          alertType: "neutral",
        });
        return;
      }
      await action();
    } catch (error) {
      alert({
        title: "Google Drive",
        body:
          error instanceof Error
            ? error.message
            : typeof error === "string"
              ? error
              : t(
                  "googleDrive.failed",
                  "Không thể hoàn tất thao tác Google Drive.",
                ),
        alertType: "error",
        privateBody: true,
      });
    } finally {
      running.current = false;
      setBusy(false);
    }
  };

  return {
    supported,
    configured,
    busy,
    disconnect: () =>
      run(async () => {
        await disconnectGoogleDrive();
      }),
    browse: (onFiles: (files: File[]) => Promise<void>) =>
      run(async () => {
        const { accessToken, docs } = await selectGoogleDriveFiles();
        const files: File[] = [];
        try {
          for (const doc of docs)
            files.push(await downloadGoogleDriveFile(doc, accessToken));
        } finally {
          // Preserve successful downloads if another file fails, and open a
          // multi-selection together so every selected file reaches the viewer.
          if (files.length) await onFiles(files);
        }
      }),
    save: (getFiles: () => Promise<File[]>, chooseFolder = false) =>
      run(async () => {
        let folderId: string | undefined;
        let accessToken: string;
        if (chooseFolder) {
          const selection = await selectGoogleDriveFiles(true);
          const [folder] = selection.docs;
          if (!folder) return;
          folderId = folder.id;
          accessToken = selection.accessToken;
        } else {
          accessToken = await authorizeGoogleDrive();
        }
        const files = await getFiles();
        let saved = 0;
        try {
          for (const file of files) {
            await uploadGoogleDriveFile(file, accessToken, folderId);
            saved++;
          }
        } catch (error) {
          throw new Error(
            t(
              "googleDrive.partialFailure",
              "Đã lưu {{saved}}/{{total}} file. {{message}}",
              {
                saved,
                total: files.length,
                message: error instanceof Error ? error.message : String(error),
              },
            ),
            { cause: error },
          );
        }
        if (saved)
          alert({
            title: "Google Drive",
            body: t(
              "googleDrive.saved",
              "Đã lưu {{count}} bản sao lên Google Drive.",
              { count: saved },
            ),
            alertType: "success",
          });
      }),
  };
}
