import { Tooltip, Popover, TextInput, Stack } from "@mantine/core";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { Icon } from "@editor/ui/Icon";
import { Button } from "@editor/ui/Button";
import type { FirstLinkTarget } from "@editor/components/viewer/useAnnotationMenuHandlers";
import "@editor/components/viewer/TextSelectionMenu.css";
import { privateContentClassName } from "@editor/components/shared/privateContentClassName";

export function DeleteButton({ onDelete }: { onDelete: () => void }) {
  const { t } = useTranslation();
  return (
    <Tooltip label={t("annotation.delete", "Delete")} withArrow>
      <button
        type="button"
        className="embedpdf-floating-btn embedpdf-floating-btn-danger"
        onClick={onDelete}
        aria-label={t("annotation.delete", "Delete")}
      >
        <Icon name="trash" size={18} />
      </button>
    </Tooltip>
  );
}

export function EditTextButton({ onEdit }: { onEdit: () => void }) {
  const { t } = useTranslation();
  return (
    <Tooltip label={t("annotation.editText", "Edit Text")} withArrow>
      <button
        type="button"
        className="embedpdf-floating-btn"
        onClick={onEdit}
        aria-label={t("annotation.editText", "Edit Text")}
      >
        <Icon name="pencil" size={18} />
      </button>
    </Tooltip>
  );
}

interface LinkButtonProps {
  firstLinkTarget: FirstLinkTarget | null;
  onGoToLink: () => void;
  onAddLink: (url: string) => void;
}

export function LinkButton({
  firstLinkTarget,
  onGoToLink,
  onAddLink,
}: LinkButtonProps) {
  const { t } = useTranslation();
  const [open, setOpen] = useState(false);
  const [url, setUrl] = useState("");

  if (firstLinkTarget) {
    return (
      <Tooltip label={t("viewer.comments.goToLink", "Go to link")} withArrow>
        <button
          type="button"
          className="embedpdf-floating-btn"
          onClick={onGoToLink}
          aria-label={t("viewer.comments.goToLink", "Go to link")}
        >
          <Icon name="external-link" size={18} />
        </button>
      </Tooltip>
    );
  }

  return (
    <Popover
      opened={open}
      onClose={() => setOpen(false)}
      position="top"
      withArrow
    >
      <Popover.Target>
        <Tooltip label={t("viewer.comments.addLink", "Add link")} withArrow>
          <button
            type="button"
            className="embedpdf-floating-btn"
            onClick={() => setOpen((o) => !o)}
            aria-label={t("viewer.comments.addLink", "Add link")}
          >
            <Icon name="link" size="1.25rem" />
          </button>
        </Tooltip>
      </Popover.Target>
      <Popover.Dropdown>
        <Stack gap="xs">
          <TextInput
            placeholder="https://..."
            value={url}
            className={privateContentClassName}
            onChange={(e) => setUrl(e.currentTarget.value)}
            size="sm"
            style={{ minWidth: 220 }}
          />
          <Button
            size="sm"
            disabled={!url.trim()}
            onClick={() => {
              onAddLink(url);
              setUrl("");
              setOpen(false);
            }}
          >
            {t("viewer.comments.addLink", "Add link")}
          </Button>
        </Stack>
      </Popover.Dropdown>
    </Popover>
  );
}
