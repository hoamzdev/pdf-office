import {
  useCallback,
  useEffect,
  useMemo,
  useRef,
  useState,
  type PointerEvent as ReactPointerEvent,
  type RefObject,
} from "react";

export type SectorSide = "left" | "right";

export const LEFT_SIDEBAR_DEFAULT_WIDTH = 260;
export const LEFT_SIDEBAR_MIN_WIDTH = 190;
export const LEFT_SIDEBAR_MAX_WIDTH = 520;

export const RIGHT_PANEL_DEFAULT_WIDTH = 296;
export const RIGHT_PANEL_MIN_WIDTH = 240;
export const RIGHT_PANEL_MAX_WIDTH = 640;

export const WORKBENCH_MIN_WIDTH = 300;
export const SECTOR_WIDTHS_STORAGE_KEY = "hvhpdf_sector_widths";

export interface StoredSectorWidths {
  left: number | null;
  right: number | null;
}

export interface EffectiveSectorWidths {
  left: number | null;
  right: number | null;
  minWorkbench: number;
  maxLeft: number;
  maxRight: number;
}

/** Clamps a pixel width to [min, max] (returning min if max < min). */
export function clampSectorWidth(
  value: number,
  min: number,
  max: number,
): number {
  const safeMax = Math.max(min, max);
  return Math.round(Math.max(min, Math.min(value, safeMax)));
}

/** Reads persisted desktop sector widths from localStorage, returning nulls on missing/invalid data. */
export function readStoredSectorWidths(): StoredSectorWidths {
  if (typeof window === "undefined") {
    return { left: null, right: null };
  }
  try {
    const raw = window.localStorage.getItem(SECTOR_WIDTHS_STORAGE_KEY);
    if (!raw) return { left: null, right: null };
    const parsed = JSON.parse(raw) as Partial<StoredSectorWidths>;
    const left =
      typeof parsed.left === "number" && Number.isFinite(parsed.left)
        ? clampSectorWidth(
            parsed.left,
            LEFT_SIDEBAR_MIN_WIDTH,
            LEFT_SIDEBAR_MAX_WIDTH,
          )
        : null;
    const right =
      typeof parsed.right === "number" && Number.isFinite(parsed.right)
        ? clampSectorWidth(
            parsed.right,
            RIGHT_PANEL_MIN_WIDTH,
            RIGHT_PANEL_MAX_WIDTH,
          )
        : null;
    return { left, right };
  } catch {
    return { left: null, right: null };
  }
}

/** Persists desktop sector widths to localStorage, ignoring storage failures (e.g. private mode). */
export function writeStoredSectorWidths(widths: StoredSectorWidths): void {
  if (typeof window === "undefined") return;
  try {
    if (widths.left === null && widths.right === null) {
      window.localStorage.removeItem(SECTOR_WIDTHS_STORAGE_KEY);
      return;
    }
    window.localStorage.setItem(
      SECTOR_WIDTHS_STORAGE_KEY,
      JSON.stringify(widths),
    );
  } catch {
    // Ignore storage quota or private-mode errors
  }
}

export interface ComputeEffectiveWidthsInput {
  containerWidth: number;
  hasLeft: boolean;
  hasRight: boolean;
  leftWidth: number | null;
  rightWidth: number | null;
  defaultLeftWidth?: number;
  defaultRightWidth?: number;
}

/**
 * Computes effective desktop sector widths and dynamic drag bounds so the center
 * workbench always retains usable space and panels never overflow narrow viewports.
 */
export function computeEffectiveSectorWidths({
  containerWidth,
  hasLeft,
  hasRight,
  leftWidth,
  rightWidth,
  defaultLeftWidth = LEFT_SIDEBAR_DEFAULT_WIDTH,
  defaultRightWidth = RIGHT_PANEL_DEFAULT_WIDTH,
}: ComputeEffectiveWidthsInput): EffectiveSectorWidths {
  const effectiveMinWorkbench =
    containerWidth > 0
      ? Math.min(
          WORKBENCH_MIN_WIDTH,
          Math.max(180, Math.floor(containerWidth * 0.28)),
        )
      : WORKBENCH_MIN_WIDTH;

  const clampedSavedLeft =
    leftWidth !== null
      ? clampSectorWidth(
          leftWidth,
          LEFT_SIDEBAR_MIN_WIDTH,
          LEFT_SIDEBAR_MAX_WIDTH,
        )
      : null;
  const clampedSavedRight =
    rightWidth !== null
      ? clampSectorWidth(
          rightWidth,
          RIGHT_PANEL_MIN_WIDTH,
          RIGHT_PANEL_MAX_WIDTH,
        )
      : null;

  if (containerWidth <= 0) {
    return {
      left: hasLeft ? clampedSavedLeft : null,
      right: hasRight ? clampedSavedRight : null,
      minWorkbench: effectiveMinWorkbench,
      maxLeft: LEFT_SIDEBAR_MAX_WIDTH,
      maxRight: RIGHT_PANEL_MAX_WIDTH,
    };
  }

  const budget = Math.max(0, containerWidth - effectiveMinWorkbench);
  const requestedLeft = hasLeft ? (clampedSavedLeft ?? defaultLeftWidth) : 0;
  const requestedRight = hasRight
    ? (clampedSavedRight ?? defaultRightWidth)
    : 0;

  let effectiveLeft: number | null = hasLeft ? clampedSavedLeft : null;
  let effectiveRight: number | null = hasRight ? clampedSavedRight : null;
  let resolvedLeft = requestedLeft;
  let resolvedRight = requestedRight;

  if (requestedLeft + requestedRight > budget) {
    if (hasLeft && !hasRight) {
      resolvedLeft = Math.max(
        Math.min(LEFT_SIDEBAR_MIN_WIDTH, budget),
        Math.min(requestedLeft, budget),
      );
      effectiveLeft = Math.round(resolvedLeft);
    } else if (!hasLeft && hasRight) {
      resolvedRight = Math.max(
        Math.min(RIGHT_PANEL_MIN_WIDTH, budget),
        Math.min(requestedRight, budget),
      );
      effectiveRight = Math.round(resolvedRight);
    } else if (hasLeft && hasRight) {
      const minBoth = LEFT_SIDEBAR_MIN_WIDTH + RIGHT_PANEL_MIN_WIDTH;
      if (budget <= minBoth) {
        const ratio = budget / minBoth;
        resolvedLeft = Math.floor(LEFT_SIDEBAR_MIN_WIDTH * ratio);
        resolvedRight = Math.max(0, budget - resolvedLeft);
      } else {
        const excessBudget = budget - minBoth;
        const leftExcess = Math.max(0, requestedLeft - LEFT_SIDEBAR_MIN_WIDTH);
        const rightExcess = Math.max(0, requestedRight - RIGHT_PANEL_MIN_WIDTH);
        const totalExcess = leftExcess + rightExcess;
        if (totalExcess > 0) {
          resolvedLeft =
            LEFT_SIDEBAR_MIN_WIDTH +
            Math.floor((excessBudget * leftExcess) / totalExcess);
          resolvedRight = Math.max(
            RIGHT_PANEL_MIN_WIDTH,
            budget - resolvedLeft,
          );
        } else {
          resolvedLeft = LEFT_SIDEBAR_MIN_WIDTH;
          resolvedRight = RIGHT_PANEL_MIN_WIDTH;
        }
      }
      effectiveLeft = Math.round(resolvedLeft);
      effectiveRight = Math.round(resolvedRight);
    }
  }

  const maxLeft = Math.max(
    LEFT_SIDEBAR_MIN_WIDTH,
    Math.min(
      LEFT_SIDEBAR_MAX_WIDTH,
      Math.floor(
        containerWidth - (hasRight ? resolvedRight : 0) - effectiveMinWorkbench,
      ),
    ),
  );
  const maxRight = Math.max(
    RIGHT_PANEL_MIN_WIDTH,
    Math.min(
      RIGHT_PANEL_MAX_WIDTH,
      Math.floor(
        containerWidth - (hasLeft ? resolvedLeft : 0) - effectiveMinWorkbench,
      ),
    ),
  );

  return {
    left: effectiveLeft,
    right: effectiveRight,
    minWorkbench: effectiveMinWorkbench,
    maxLeft,
    maxRight,
  };
}

function dispatchWindowResize(): void {
  if (typeof window === "undefined") return;
  window.requestAnimationFrame(() => {
    window.dispatchEvent(new Event("resize"));
  });
}

export interface UseResizableSectorsOptions {
  containerRef: RefObject<HTMLDivElement | null>;
  leftRef: RefObject<HTMLDivElement | null>;
  rightRef: RefObject<HTMLDivElement | null>;
  hasLeft: boolean;
  hasRight: boolean;
  defaultRightWidth?: number;
  isRtl?: boolean;
  disabled?: boolean;
}

/**
 * Manages mouse/pointer drag-resizing, keyboard resizing, clamping, and localStorage
 * persistence for the desktop workspace's left (files) and right (tools) sectors.
 */
export function useResizableSectors({
  containerRef,
  leftRef,
  rightRef,
  hasLeft,
  hasRight,
  defaultRightWidth = RIGHT_PANEL_DEFAULT_WIDTH,
  isRtl = false,
  disabled = false,
}: UseResizableSectorsOptions) {
  const [widths, setWidths] = useState<StoredSectorWidths>(() =>
    readStoredSectorWidths(),
  );
  const latestWidthsRef = useRef<StoredSectorWidths>(widths);
  const [containerWidth, setContainerWidth] = useState<number>(0);
  const [activeSide, setActiveSide] = useState<SectorSide | null>(null);
  const cleanupDragRef = useRef<(() => void) | null>(null);

  const commitWidths = useCallback(
    (next: StoredSectorWidths, persist: boolean) => {
      latestWidthsRef.current = next;
      setWidths(next);
      if (persist) {
        writeStoredSectorWidths(next);
      }
    },
    [],
  );

  // Measure the workspace row so drag bounds track viewport/window resizes.
  useEffect(() => {
    const el = containerRef.current;
    if (!el) return;

    const updateWidth = () => {
      const nextWidth = el.getBoundingClientRect().width;
      setContainerWidth((prev) =>
        Math.abs(prev - nextWidth) < 0.5 ? prev : nextWidth,
      );
    };

    updateWidth();

    if (typeof ResizeObserver !== "undefined") {
      const ro = new ResizeObserver(updateWidth);
      ro.observe(el);
      return () => ro.disconnect();
    }

    window.addEventListener("resize", updateWidth);
    return () => window.removeEventListener("resize", updateWidth);
  }, [containerRef, disabled]);

  useEffect(() => {
    return () => {
      cleanupDragRef.current?.();
    };
  }, []);

  const effective = useMemo(
    () =>
      computeEffectiveSectorWidths({
        containerWidth,
        hasLeft,
        hasRight,
        leftWidth: widths.left,
        rightWidth: widths.right,
        defaultLeftWidth: LEFT_SIDEBAR_DEFAULT_WIDTH,
        defaultRightWidth,
      }),
    [
      containerWidth,
      hasLeft,
      hasRight,
      widths.left,
      widths.right,
      defaultRightWidth,
    ],
  );

  const handleResizePointerDown = useCallback(
    (side: SectorSide, event: ReactPointerEvent<HTMLDivElement>) => {
      if (disabled || event.button !== 0) return;
      event.preventDefault();
      event.stopPropagation();

      // Tear down any orphaned drag session before starting a new one.
      cleanupDragRef.current?.();

      const startX = event.clientX;
      const measuredContainer =
        containerRef.current?.getBoundingClientRect().width ?? containerWidth;
      const measuredLeft =
        leftRef.current?.getBoundingClientRect().width ??
        effective.left ??
        LEFT_SIDEBAR_DEFAULT_WIDTH;
      const measuredRight =
        rightRef.current?.getBoundingClientRect().width ??
        effective.right ??
        defaultRightWidth;

      const startWidth = side === "left" ? measuredLeft : measuredRight;
      const minWidth =
        side === "left" ? LEFT_SIDEBAR_MIN_WIDTH : RIGHT_PANEL_MIN_WIDTH;
      const absoluteMax =
        side === "left" ? LEFT_SIDEBAR_MAX_WIDTH : RIGHT_PANEL_MAX_WIDTH;
      const otherWidth =
        side === "left"
          ? hasRight
            ? measuredRight
            : 0
          : hasLeft
            ? measuredLeft
            : 0;
      const minWorkbench =
        measuredContainer > 0
          ? Math.min(
              WORKBENCH_MIN_WIDTH,
              Math.max(180, Math.floor(measuredContainer * 0.28)),
            )
          : WORKBENCH_MIN_WIDTH;
      const maxForSide =
        measuredContainer > 0
          ? Math.max(
              minWidth,
              Math.min(
                absoluteMax,
                Math.floor(measuredContainer - otherWidth - minWorkbench),
              ),
            )
          : absoluteMax;

      const directionSign = side === "left" ? (isRtl ? -1 : 1) : isRtl ? 1 : -1;

      const prevCursor = document.body.style.cursor;
      const prevUserSelect = document.body.style.userSelect;
      document.body.style.cursor = "col-resize";
      document.body.style.userSelect = "none";
      setActiveSide(side);

      let didMove = false;

      const onPointerMove = (moveEvent: PointerEvent) => {
        const delta = moveEvent.clientX - startX;
        if (!didMove && Math.abs(delta) < 1) return;
        didMove = true;
        const nextWidth = clampSectorWidth(
          startWidth + delta * directionSign,
          minWidth,
          maxForSide,
        );
        const cur = latestWidthsRef.current;
        if (cur[side] === nextWidth) return;
        commitWidths({ ...cur, [side]: nextWidth }, false);
      };

      const finishDrag = () => {
        cleanup();
        if (didMove) {
          writeStoredSectorWidths(latestWidthsRef.current);
          dispatchWindowResize();
        }
      };

      const cleanup = () => {
        window.removeEventListener("pointermove", onPointerMove);
        window.removeEventListener("pointerup", finishDrag);
        window.removeEventListener("pointercancel", finishDrag);
        window.removeEventListener("blur", finishDrag);
        document.body.style.cursor = prevCursor;
        document.body.style.userSelect = prevUserSelect;
        setActiveSide(null);
        cleanupDragRef.current = null;
      };

      cleanupDragRef.current = cleanup;
      window.addEventListener("pointermove", onPointerMove);
      window.addEventListener("pointerup", finishDrag);
      window.addEventListener("pointercancel", finishDrag);
      window.addEventListener("blur", finishDrag);
    },
    [
      disabled,
      containerRef,
      containerWidth,
      leftRef,
      rightRef,
      effective.left,
      effective.right,
      defaultRightWidth,
      hasLeft,
      hasRight,
      isRtl,
      commitWidths,
    ],
  );

  const stepResize = useCallback(
    (side: SectorSide, deltaPx: number) => {
      if (disabled) return;
      const minWidth =
        side === "left" ? LEFT_SIDEBAR_MIN_WIDTH : RIGHT_PANEL_MIN_WIDTH;
      const maxWidth = side === "left" ? effective.maxLeft : effective.maxRight;
      const current =
        side === "left"
          ? (effective.left ??
            leftRef.current?.getBoundingClientRect().width ??
            LEFT_SIDEBAR_DEFAULT_WIDTH)
          : (effective.right ??
            rightRef.current?.getBoundingClientRect().width ??
            defaultRightWidth);
      const nextWidth = clampSectorWidth(current + deltaPx, minWidth, maxWidth);
      commitWidths({ ...latestWidthsRef.current, [side]: nextWidth }, true);
      dispatchWindowResize();
    },
    [
      disabled,
      effective.maxLeft,
      effective.maxRight,
      effective.left,
      effective.right,
      leftRef,
      rightRef,
      defaultRightWidth,
      commitWidths,
    ],
  );

  const resetSectorWidth = useCallback(
    (side: SectorSide) => {
      if (disabled) return;
      const cur = latestWidthsRef.current;
      if (cur[side] === null) return;
      commitWidths({ ...cur, [side]: null }, true);
      dispatchWindowResize();
    },
    [disabled, commitWidths],
  );

  return {
    activeSide,
    effectiveLeftWidth: effective.left,
    effectiveRightWidth: effective.right,
    maxLeftWidth: effective.maxLeft,
    maxRightWidth: effective.maxRight,
    handleResizePointerDown,
    stepResize,
    resetSectorWidth,
  };
}
