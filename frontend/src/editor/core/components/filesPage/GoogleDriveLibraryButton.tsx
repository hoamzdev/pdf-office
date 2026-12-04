import { useState } from "react";
import { Group, Modal, Stack, Text } from "@mantine/core";
import { useTranslation } from "react-i18next";
import { Button } from "@editor/ui/Button";
import { Icon } from "@editor/ui/Icon";
import { useGoogleDriveActions } from "@editor/hooks/useGoogleDriveActions";
import { fileStorage } from "@editor/services/fileStorage";
import { materializeServerStubs } from "@editor/services/fileSyncService";
import { enforceExportPolicies } from "@editor/services/policyExport";
import type { HVHFileStub } from "@editor/types/fileContext";
import { useFileActions } from "@editor/contexts/FileContext";

export function GoogleDriveLibraryButton({
  selectedFiles,
  onImport,
  onOpen,
}: {
  selectedFiles: HVHFileStub[];
  onImport: (files: File[]) => Promise<void>;
  onOpen: (files: File[]) => Promise<void>;
}) {
  const { t } = useTranslation();
  const [opened, setOpened] = useState(false);
  const drive = useGoogleDriveActions();
  const { actions } = useFileActions();
  if (!drive.supported) return null;

  const getFiles = async () => {
    const { stubs, successfulSourceCount } = await materializeServerStubs(
      selectedFiles,
      {
        addFiles: actions.addFilesWithOptions,
        updateStub: actions.updateHVHFileStub,
      },
    );
    if (successfulSourceCount !== selectedFiles.length)
      throw new Error(
        t(
          "googleDrive.materializeFailed",
          "Không tải được đầy đủ các file đã chọn. Hãy thử lại.",
        ),
      );
    const files: File[] = [];
    for (const stub of stubs) {
      const file = await fileStorage.getHVHFile(stub.id);
      if (!file)
        throw new Error(
          t(
            "googleDrive.fileMissing",
            "Không tìm thấy nội dung file {{name}}.",
            { name: stub.name },
          ),
        );
      files.push(new File([file], stub.name, { type: file.type }));
    }
    return enforceExportPolicies(
      files,
      stubs.map((file) => file.id),
    );
  };

  return (
    <>
      <Button
        variant="tertiary"
        size="sm"
        leftSection={<Icon name="googledrive" size={18} />}
        onClick={() => setOpened(true)}
      >
        Google Drive
      </Button>
      <Modal
        opened={opened}
        onClose={() => {
          if (!drive.busy) setOpened(false);
        }}
        title="Google Drive"
        centered
        closeOnClickOutside={!drive.busy}
        closeOnEscape={!drive.busy}
        withCloseButton={!drive.busy}
      >
        <Stack>
          <Text size="sm">
            {drive.configured
              ? t(
                  "googleDrive.description",
                  "Duyệt tài liệu trên Drive để mở hoặc nhập vào thư viện HVH. File Google Docs, Sheets và Slides được mở dưới dạng PDF.",
                )
              : t(
                  "googleDrive.notConfigured",
                  "Google Drive chưa được cấu hình. Liên hệ quản trị viên để bật tính năng này.",
                )}
          </Text>
          {drive.configured && (
            <>
              <Group>
                <Button
                  disabled={drive.busy}
                  onClick={() =>
                    void drive.browse(async (files) => {
                      await onOpen(files);
                      setOpened(false);
                    })
                  }
                >
                  {t("googleDrive.open", "Mở file từ Drive")}
                </Button>
                <Button
                  variant="secondary"
                  disabled={drive.busy}
                  onClick={() => void drive.browse(onImport)}
                >
                  {t("googleDrive.import", "Nhập vào thư viện")}
                </Button>
              </Group>
              <Text size="sm">
                {t(
                  "googleDrive.saveDescription",
                  "Chọn file trong thư viện để lưu bản sao lên Drive. Bạn cũng có thể lưu kết quả từ menu lưu của trình chỉnh sửa.",
                )}
              </Text>
              <Button
                disabled={drive.busy || selectedFiles.length === 0}
                onClick={() => void drive.save(getFiles)}
              >
                {t(
                  "googleDrive.saveSelected",
                  "Lưu {{count}} file vào Drive của tôi",
                  { count: selectedFiles.length },
                )}
              </Button>
              <Button
                variant="secondary"
                disabled={drive.busy || selectedFiles.length === 0}
                onClick={() => void drive.save(getFiles, true)}
              >
                {t(
                  "googleDrive.saveToFolder",
                  "Chọn thư mục Drive và lưu bản sao",
                )}
              </Button>
              {drive.busy && (
                <Text size="sm" role="status">
                  {t("googleDrive.working", "Đang làm việc với Google Drive…")}
                </Text>
              )}
              <Button
                variant="tertiary"
                disabled={drive.busy}
                onClick={() => {
                  drive.disconnect();
                }}
              >
                {t("googleDrive.disconnect", "Ngắt kết nối / đổi tài khoản")}
              </Button>
            </>
          )}
        </Stack>
      </Modal>
    </>
  );
}
