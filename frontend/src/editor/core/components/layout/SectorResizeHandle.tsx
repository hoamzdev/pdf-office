import type { KeyboardEvent, PointerEvent } from "react";
import type { SectorSide } from "@editor/hooks/useResizableSectors";
import "@editor/components/layout/SectorResizeHandle.css";

const STEP_NORMAL_PX = 16;
const STEP_FAST_PX = 48;

export interface SectorResizeHandleProps {
  side: SectorSide;
  isDragging: boolean;
  currentWidth: number;
  minWidth: number;
  maxWidth: number;
  isRtl?: boolean;
  ariaLabel: string;
  onPointerDown: (event: PointerEvent<HTMLDivElement>) => void;
  onDoubleClick: () => void;
  onStepResize: (deltaPx: number) => void;
}

/**
 * Zero-width vertical separator placed between adjacent desktop workspace sectors.
 * Provides a centered 10px pointer hitbox, hover/active visual cue, keyboard arrow
 * resizing, and double-click reset to the sector's default width.
 */
export function SectorResizeHandle({
  side,
  isDragging,
  currentWidth,
  minWidth,
  maxWidth,
  isRtl = false,
  ariaLabel,
  onPointerDown,
  onDoubleClick,
  onStepResize,
}: SectorResizeHandleProps) {
  const handleKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    const step = event.shiftKey ? STEP_FAST_PX : STEP_NORMAL_PX;
    const growDir = side === "left" ? (isRtl ? -1 : 1) : isRtl ? 1 : -1;

    if (event.key === "ArrowLeft") {
      event.preventDefault();
      onStepResize(-step * growDir);
    } else if (event.key === "ArrowRight") {
      event.preventDefault();
      onStepResize(step * growDir);
    } else if (event.key === "Home" || event.key === "Enter") {
      event.preventDefault();
      onDoubleClick();
    }
  };

  return (
    <div
      role="separator"
      aria-orientation="vertical"
      aria-label={ariaLabel}
      aria-valuenow={Math.round(currentWidth)}
      aria-valuemin={minWidth}
      aria-valuemax={maxWidth}
      tabIndex={0}
      data-sector-resize={side}
      data-dragging={isDragging ? "true" : undefined}
      className="sector-resize-handle"
      onPointerDown={onPointerDown}
      onDoubleClick={onDoubleClick}
      onKeyDown={handleKeyDown}
    >
      <div className="sector-resize-handle__hitbox" />
      <div className="sector-resize-handle__line" aria-hidden="true" />
    </div>
  );
}
