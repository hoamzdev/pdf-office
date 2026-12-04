import { Fragment, type ReactNode } from "react";
import { useTranslation } from "react-i18next";
import { useLocalProcessingOnly } from "@editor/hooks/useLocalProcessingOnly";
import { Button, type ButtonProps } from "@editor/ui/Button";
import { Icon } from "@editor/ui/Icon";
import type { FilesPageTab } from "@editor/contexts/FilesPageContext";

/** Shared view navigation; each host owns its remembered browsing state. */
export function LibraryTabs({
  currentTab,
  onChange,
  onOpenRoot,
  rootDropHandlers,
  googleDriveEnabled = false,
  breadcrumbs,
  actions,
}: {
  currentTab: FilesPageTab;
  onChange: (tab: FilesPageTab) => void;
  /** The active library tab returns to root; switching tabs restores the remembered folder. */
  onOpenRoot: () => void;
  rootDropHandlers?: Pick<ButtonProps, "onDragOver" | "onDrop">;
  googleDriveEnabled?: boolean;
  breadcrumbs?: ReactNode;
  actions?: ReactNode;
}) {
  const { t } = useTranslation();
  const localOnly = useLocalProcessingOnly();
  const tabs: { id: FilesPageTab; label: string; icon?: "googledrive" }[] = [
    { id: "recent", label: t("filesPage.recentFiles", "Recents") },
    ...(googleDriveEnabled && !localOnly
      ? [
          {
            id: "googleDrive" as const,
            label: t("filesPage.googleDrive", "Google Drive"),
            icon: "googledrive" as const,
          },
        ]
      : []),
  ];
  return (
    <div className="files-page-navigation">
      <nav
        className="files-page-view-tabs"
        aria-label={t("filePicker.sources", "File sources")}
      >
        {tabs.map((tab) => (
          <Fragment key={tab.id}>
            <Button
              variant={currentTab === tab.id ? "primary" : "tertiary"}
              shape="pill"
              size="sm"
              leftSection={
                tab.icon ? <Icon name={tab.icon} size={16} /> : undefined
              }
              aria-pressed={currentTab === tab.id}
              onClick={() =>
                tab.id === "all" && currentTab === "all"
                  ? onOpenRoot()
                  : onChange(tab.id)
              }
              {...(tab.id === "all" ? rootDropHandlers : undefined)}
            >
              {tab.label}
            </Button>
            {tab.id === "all" && currentTab === "all" && breadcrumbs}
          </Fragment>
        ))}
      </nav>
      {actions}
    </div>
  );
}
