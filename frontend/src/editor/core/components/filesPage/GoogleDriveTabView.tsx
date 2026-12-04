import { useCallback, useEffect, useRef, useState } from "react";
import { Group, Loader, Stack, Text, TextInput } from "@mantine/core";
import { useTranslation } from "react-i18next";
import { alert } from "@editor/components/toast";
import { Button } from "@editor/ui/Button";
import { Icon } from "@editor/ui/Icon";
import {
  authorizeGoogleDrive,
  disconnectGoogleDrive,
  downloadGoogleDriveFile,
  GOOGLE_DRIVE_FOLDER_MIME,
  googleDriveConfigured,
  isGoogleDriveConnected,
  listGoogleDriveFiles,
  uploadGoogleDriveFile,
  type GoogleDriveItem,
} from "@editor/services/googleDriveService";

interface BreadcrumbFolder {
  id: string;
  name: string;
}

function formatFileSize(raw?: string): string {
  if (!raw) return "";
  const bytes = Number(raw);
  if (!Number.isFinite(bytes) || bytes <= 0) return "";
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  if (bytes < 1024 * 1024 * 1024)
    return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
  return `${(bytes / (1024 * 1024 * 1024)).toFixed(1)} GB`;
}

function formatModifiedTime(raw?: string): string {
  if (!raw) return "";
  const date = new Date(raw);
  if (Number.isNaN(date.getTime())) return "";
  return date.toLocaleString("vi-VN", {
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

function fileTypeLabel(mimeType: string): string {
  if (mimeType === GOOGLE_DRIVE_FOLDER_MIME) return "Thư mục";
  if (mimeType === "application/pdf") return "PDF";
  if (mimeType === "application/vnd.google-apps.document") return "Google Docs";
  if (mimeType === "application/vnd.google-apps.spreadsheet")
    return "Google Sheets";
  if (mimeType === "application/vnd.google-apps.presentation")
    return "Google Slides";
  if (mimeType === "application/vnd.google-apps.drawing")
    return "Google Drawings";
  if (mimeType.startsWith("image/")) return "Hình ảnh";
  return "";
}

export function GoogleDriveTabView({
  onOpen,
  onImport,
}: {
  onOpen: (files: File[]) => Promise<void>;
  onImport: (files: File[]) => Promise<void>;
}) {
  const { t } = useTranslation();
  const configured = googleDriveConfigured();
  const [connected, setConnected] = useState<boolean>(() =>
    isGoogleDriveConnected(),
  );
  const [breadcrumbs, setBreadcrumbs] = useState<BreadcrumbFolder[]>([
    { id: "root", name: t("googleDrive.myDrive", "Drive của tôi") },
  ]);
  const [items, setItems] = useState<GoogleDriveItem[]>([]);
  const [nextPageToken, setNextPageToken] = useState<string | undefined>();
  const [loading, setLoading] = useState(false);
  const [loadingMore, setLoadingMore] = useState(false);
  const [busyItemId, setBusyItemId] = useState<string | null>(null);
  const [uploading, setUploading] = useState(false);
  const [searchInput, setSearchInput] = useState("");
  const [activeSearch, setActiveSearch] = useState("");
  const [error, setError] = useState<string | null>(null);
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  const currentFolder = breadcrumbs[breadcrumbs.length - 1];

  const loadFolder = useCallback(
    async (
      folderId: string,
      search: string,
      pageToken?: string,
      append = false,
    ) => {
      setError(null);
      if (append) setLoadingMore(true);
      else setLoading(true);
      try {
        const accessToken = await authorizeGoogleDrive();
        setConnected(true);
        const result = await listGoogleDriveFiles(accessToken, {
          folderId,
          search: search || undefined,
          pageToken,
        });
        setItems((prev) =>
          append ? [...prev, ...result.files] : result.files,
        );
        setNextPageToken(result.nextPageToken);
      } catch (err) {
        console.error("[GoogleDriveTabView] loadFolder failed:", err);
        setError(
          err instanceof Error
            ? err.message
            : t("common.genericError", "Có lỗi xảy ra. Vui lòng thử lại."),
        );
        if (!isGoogleDriveConnected()) setConnected(false);
      } finally {
        setLoading(false);
        setLoadingMore(false);
      }
    },
    [t],
  );

  useEffect(() => {
    if (!configured || !connected) return;
    void loadFolder(currentFolder.id, activeSearch);
  }, [configured, connected, currentFolder.id, activeSearch, loadFolder]);

  const handleConnect = async () => {
    await loadFolder(currentFolder.id, activeSearch);
  };

  const handleDisconnect = async () => {
    setLoading(true);
    try {
      await disconnectGoogleDrive();
      setConnected(false);
      setItems([]);
      setNextPageToken(undefined);
      setError(null);
      setBreadcrumbs([
        { id: "root", name: t("googleDrive.myDrive", "Drive của tôi") },
      ]);
      setSearchInput("");
      setActiveSearch("");
    } catch (err) {
      console.error("[GoogleDriveTabView] action failed:", err);
      alert({
        title: "Google Drive",
        body:
          err instanceof Error
            ? err.message
            : t("common.genericError", "Có lỗi xảy ra. Vui lòng thử lại."),
        alertType: "error",
        privateBody: true,
      });
    } finally {
      setLoading(false);
    }
  };

  const handleOpenItem = async (
    item: GoogleDriveItem,
    mode: "open" | "import",
  ) => {
    if (item.mimeType === GOOGLE_DRIVE_FOLDER_MIME) {
      setActiveSearch("");
      setSearchInput("");
      setBreadcrumbs((prev) => [...prev, { id: item.id, name: item.name }]);
      return;
    }
    if (busyItemId) return;
    setBusyItemId(item.id);
    try {
      const accessToken = await authorizeGoogleDrive();
      const file = await downloadGoogleDriveFile(
        {
          id: item.id,
          name: item.name,
          mimeType: item.mimeType,
          resourceKey: item.resourceKey,
        } as google.picker.DocumentObject,
        accessToken,
      );
      if (mode === "open") {
        await onOpen([file]);
      } else {
        await onImport([file]);
        alert({
          title: "Google Drive",
          body: t("googleDrive.imported", "Đã nhập {{name}} vào Gần đây.", {
            name: file.name,
          }),
          alertType: "success",
        });
      }
    } catch (err) {
      console.error("[GoogleDriveTabView] action failed:", err);
      alert({
        title: "Google Drive",
        body:
          err instanceof Error
            ? err.message
            : t("common.genericError", "Có lỗi xảy ra. Vui lòng thử lại."),
        alertType: "error",
        privateBody: true,
      });
    } finally {
      setBusyItemId(null);
    }
  };

  const handleUploadFiles = async (fileList: FileList | null) => {
    if (!fileList || fileList.length === 0) return;
    setUploading(true);
    try {
      const accessToken = await authorizeGoogleDrive();
      const targetFolderId =
        currentFolder.id === "root" ? undefined : currentFolder.id;
      const files = Array.from(fileList);
      for (const file of files) {
        await uploadGoogleDriveFile(file, accessToken, targetFolderId);
      }
      alert({
        title: "Google Drive",
        body: t(
          "googleDrive.saved",
          "Đã lưu {{count}} bản sao lên Google Drive.",
          { count: files.length },
        ),
        alertType: "success",
      });
      await loadFolder(currentFolder.id, activeSearch);
    } catch (err) {
      console.error("[GoogleDriveTabView] action failed:", err);
      alert({
        title: "Google Drive",
        body:
          err instanceof Error
            ? err.message
            : t("common.genericError", "Có lỗi xảy ra. Vui lòng thử lại."),
        alertType: "error",
        privateBody: true,
      });
    } finally {
      setUploading(false);
      if (fileInputRef.current) fileInputRef.current.value = "";
    }
  };

  if (!configured) {
    return (
      <div style={{ padding: "2.5rem 1.5rem", textAlign: "center" }}>
        <Stack align="center" gap="md">
          <Icon name="googledrive" size={40} />
          <Text size="sm" c="dimmed">
            {t(
              "googleDrive.notConfigured",
              "Google Drive chưa được cấu hình. Liên hệ quản trị viên để bật tính năng này.",
            )}
          </Text>
        </Stack>
      </div>
    );
  }

  if (!connected) {
    return (
      <div style={{ padding: "3rem 1.5rem", textAlign: "center" }}>
        <Stack align="center" gap="md" maw={440} mx="auto">
          <Icon name="googledrive" size={44} />
          <Text fw={600} size="lg">
            {t("googleDrive.connectTitle", "Kết nối Google Drive")}
          </Text>
          <Text size="sm" c="dimmed">
            {t(
              "googleDrive.connectDescription",
              "Đăng nhập một lần để duyệt danh sách file trên Google Drive, mở trực tiếp vào HVH PDF hoặc tải file lên Drive mà không cần đăng nhập lại.",
            )}
          </Text>
          {error && (
            <Text size="sm" c="red">
              {error}
            </Text>
          )}
          <Button
            leftSection={<Icon name="googledrive" size={18} />}
            disabled={loading}
            onClick={() => void handleConnect()}
          >
            {loading
              ? t("googleDrive.connecting", "Đang kết nối…")
              : t("googleDrive.connect", "Kết nối Google Drive")}
          </Button>
        </Stack>
      </div>
    );
  }

  return (
    <div style={{ padding: "0.75rem 1.25rem 1.5rem" }}>
      <input
        ref={fileInputRef}
        type="file"
        multiple
        style={{ display: "none" }}
        onChange={(e) => void handleUploadFiles(e.target.files)}
      />

      <Group
        justify="space-between"
        align="center"
        mb="sm"
        wrap="wrap"
        gap="sm"
      >
        <Group gap={6} wrap="wrap">
          {breadcrumbs.map((crumb, index) => {
            const isLast = index === breadcrumbs.length - 1 && !activeSearch;
            return (
              <Group key={crumb.id} gap={4}>
                {index > 0 && <Icon name="chevron-right" size={14} />}
                <Button
                  size="xs"
                  variant={isLast ? "secondary" : "tertiary"}
                  onClick={() => {
                    setActiveSearch("");
                    setSearchInput("");
                    setBreadcrumbs((prev) => prev.slice(0, index + 1));
                  }}
                >
                  {crumb.name}
                </Button>
              </Group>
            );
          })}
          {activeSearch && (
            <Group gap={4}>
              <Icon name="chevron-right" size={14} />
              <Text size="xs" c="dimmed">
                {t("googleDrive.searchResults", 'Tìm kiếm: "{{query}}"', {
                  query: activeSearch,
                })}
              </Text>
            </Group>
          )}
        </Group>

        <Group gap="xs" wrap="wrap">
          <form
            onSubmit={(e) => {
              e.preventDefault();
              setActiveSearch(searchInput.trim());
            }}
            style={{ display: "flex", gap: "0.4rem", alignItems: "center" }}
          >
            <TextInput
              size="xs"
              placeholder={t(
                "googleDrive.searchPlaceholder",
                "Tìm trên Drive…",
              )}
              value={searchInput}
              onChange={(e) => {
                const value = e.currentTarget.value;
                setSearchInput(value);
                if (!value.trim() && activeSearch) setActiveSearch("");
              }}
              style={{ width: 200 }}
            />
            <Button size="xs" variant="secondary" type="submit">
              {t("googleDrive.search", "Tìm")}
            </Button>
          </form>

          <Button
            size="xs"
            variant="secondary"
            disabled={uploading || loading}
            onClick={() => fileInputRef.current?.click()}
          >
            {uploading
              ? t("googleDrive.uploading", "Đang tải lên…")
              : t("googleDrive.upload", "Tải file lên")}
          </Button>

          <Button
            size="xs"
            variant="tertiary"
            disabled={loading}
            onClick={() => void loadFolder(currentFolder.id, activeSearch)}
          >
            {t("googleDrive.refresh", "Làm mới")}
          </Button>

          <Button
            size="xs"
            variant="tertiary"
            disabled={loading || uploading}
            onClick={() => void handleDisconnect()}
          >
            {t("googleDrive.disconnect", "Ngắt kết nối / đổi tài khoản")}
          </Button>
        </Group>
      </Group>

      {error && (
        <div
          role="alert"
          style={{
            padding: "0.65rem 0.9rem",
            marginBottom: "0.75rem",
            borderRadius: "8px",
            border: "1px solid var(--c-border-subtle)",
            background:
              "color-mix(in srgb, var(--mantine-color-red-6) 10%, transparent)",
            display: "flex",
            justifyContent: "space-between",
            alignItems: "center",
            gap: "0.75rem",
          }}
        >
          <Text size="sm">{error}</Text>
          <Button
            size="xs"
            variant="secondary"
            onClick={() => void loadFolder(currentFolder.id, activeSearch)}
          >
            {t("googleDrive.retry", "Thử lại")}
          </Button>
        </div>
      )}

      {loading ? (
        <Stack align="center" py="xl" gap="xs">
          <Loader size="sm" />
          <Text size="sm" c="dimmed">
            {t(
              "googleDrive.loading",
              "Đang tải danh sách file từ Google Drive…",
            )}
          </Text>
        </Stack>
      ) : items.length === 0 ? (
        <Stack align="center" py="xl" gap="xs">
          <Text size="sm" c="dimmed">
            {activeSearch
              ? t(
                  "googleDrive.noSearchResults",
                  "Không tìm thấy file nào khớp trên Google Drive.",
                )
              : t("googleDrive.emptyFolder", "Thư mục này chưa có file nào.")}
          </Text>
        </Stack>
      ) : (
        <div
          style={{
            border: "1px solid var(--c-border-subtle)",
            borderRadius: "10px",
            overflow: "hidden",
          }}
        >
          {items.map((item, idx) => {
            const isFolder = item.mimeType === GOOGLE_DRIVE_FOLDER_MIME;
            const isBusy = busyItemId === item.id;
            const typeLabel = fileTypeLabel(item.mimeType);
            const sizeLabel = formatFileSize(item.size);
            const dateLabel = formatModifiedTime(item.modifiedTime);
            return (
              <div
                key={item.id}
                onClick={() => {
                  if (isFolder) void handleOpenItem(item, "open");
                }}
                onDoubleClick={() => void handleOpenItem(item, "open")}
                style={{
                  display: "flex",
                  alignItems: "center",
                  justifyContent: "space-between",
                  gap: "0.75rem",
                  padding: "0.65rem 0.9rem",
                  cursor: isFolder ? "pointer" : "default",
                  borderTop:
                    idx === 0 ? "none" : "1px solid var(--c-border-subtle)",
                }}
              >
                <div
                  style={{
                    display: "flex",
                    alignItems: "center",
                    gap: "0.65rem",
                    minWidth: 0,
                    flex: 1,
                  }}
                >
                  <Icon name={isFolder ? "folder" : "file-text"} size={18} />
                  <div style={{ minWidth: 0, flex: 1 }}>
                    <Text size="sm" fw={isFolder ? 600 : 500} truncate>
                      {item.name}
                    </Text>
                    <Text size="xs" c="dimmed" truncate>
                      {[typeLabel, sizeLabel, dateLabel]
                        .filter(Boolean)
                        .join(" · ")}
                    </Text>
                  </div>
                </div>

                <Group gap="xs" wrap="nowrap">
                  {isFolder ? (
                    <Button
                      size="xs"
                      variant="tertiary"
                      onClick={(e) => {
                        e.stopPropagation();
                        void handleOpenItem(item, "open");
                      }}
                    >
                      {t("googleDrive.openFolder", "Mở thư mục")}
                    </Button>
                  ) : (
                    <>
                      <Button
                        size="xs"
                        disabled={Boolean(busyItemId)}
                        onClick={(e) => {
                          e.stopPropagation();
                          void handleOpenItem(item, "open");
                        }}
                      >
                        {isBusy
                          ? t("googleDrive.opening", "Đang mở…")
                          : t("googleDrive.openFile", "Mở")}
                      </Button>
                      <Button
                        size="xs"
                        variant="secondary"
                        disabled={Boolean(busyItemId)}
                        onClick={(e) => {
                          e.stopPropagation();
                          void handleOpenItem(item, "import");
                        }}
                      >
                        {t("googleDrive.importShort", "Nhập")}
                      </Button>
                    </>
                  )}
                </Group>
              </div>
            );
          })}
        </div>
      )}

      {nextPageToken && !loading && (
        <Group justify="center" mt="md">
          <Button
            size="sm"
            variant="secondary"
            disabled={loadingMore}
            onClick={() =>
              void loadFolder(
                currentFolder.id,
                activeSearch,
                nextPageToken,
                true,
              )
            }
          >
            {loadingMore
              ? t("googleDrive.loadingMore", "Đang tải thêm…")
              : t("googleDrive.loadMore", "Tải thêm")}
          </Button>
        </Group>
      )}
    </div>
  );
}
