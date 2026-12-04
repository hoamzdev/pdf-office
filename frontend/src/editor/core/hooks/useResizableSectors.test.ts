import { describe, it, expect, beforeEach, vi } from "vitest";
import { renderHook, act } from "@testing-library/react";
import {
  LEFT_SIDEBAR_DEFAULT_WIDTH,
  LEFT_SIDEBAR_MAX_WIDTH,
  LEFT_SIDEBAR_MIN_WIDTH,
  RIGHT_PANEL_DEFAULT_WIDTH,
  RIGHT_PANEL_MAX_WIDTH,
  RIGHT_PANEL_MIN_WIDTH,
  SECTOR_WIDTHS_STORAGE_KEY,
  clampSectorWidth,
  computeEffectiveSectorWidths,
  readStoredSectorWidths,
  useResizableSectors,
  writeStoredSectorWidths,
} from "@editor/hooks/useResizableSectors";

function createMockElement(width: number): HTMLDivElement {
  const el = document.createElement("div");
  el.getBoundingClientRect = () => ({
    width,
    height: 800,
    top: 0,
    left: 0,
    right: width,
    bottom: 800,
    x: 0,
    y: 0,
    toJSON: () => ({}),
  });
  return el;
}

describe("useResizableSectors helpers", () => {
  beforeEach(() => {
    window.localStorage.clear();
  });

  it("clamps widths to [min, max]", () => {
    expect(clampSectorWidth(100, 190, 520)).toBe(190);
    expect(clampSectorWidth(600, 190, 520)).toBe(520);
    expect(clampSectorWidth(312.6, 190, 520)).toBe(313);
    expect(clampSectorWidth(200, 240, 180)).toBe(240);
  });

  it("reads and writes stored widths safely", () => {
    expect(readStoredSectorWidths()).toEqual({ left: null, right: null });

    writeStoredSectorWidths({ left: 320, right: 410 });
    expect(readStoredSectorWidths()).toEqual({ left: 320, right: 410 });

    writeStoredSectorWidths({ left: 50, right: 9999 });
    expect(readStoredSectorWidths()).toEqual({
      left: LEFT_SIDEBAR_MIN_WIDTH,
      right: RIGHT_PANEL_MAX_WIDTH,
    });

    writeStoredSectorWidths({ left: null, right: null });
    expect(window.localStorage.getItem(SECTOR_WIDTHS_STORAGE_KEY)).toBeNull();
  });

  it("handles corrupt localStorage JSON gracefully", () => {
    window.localStorage.setItem(SECTOR_WIDTHS_STORAGE_KEY, "{not-json");
    expect(readStoredSectorWidths()).toEqual({ left: null, right: null });
  });

  it("preserves customized widths when container has sufficient budget", () => {
    const res = computeEffectiveSectorWidths({
      containerWidth: 1400,
      hasLeft: true,
      hasRight: true,
      leftWidth: 340,
      rightWidth: 420,
    });
    expect(res.left).toBe(340);
    expect(res.right).toBe(420);
    expect(res.minWorkbench).toBe(300);
  });

  it("keeps null defaults when user has not customized and budget allows", () => {
    const res = computeEffectiveSectorWidths({
      containerWidth: 1200,
      hasLeft: true,
      hasRight: true,
      leftWidth: null,
      rightWidth: null,
    });
    expect(res.left).toBeNull();
    expect(res.right).toBeNull();
    expect(res.maxLeft).toBe(LEFT_SIDEBAR_MAX_WIDTH);
    expect(res.maxRight).toBe(RIGHT_PANEL_MAX_WIDTH);
  });

  it("clamps sidebars proportionally on narrow viewports so workbench keeps min width", () => {
    const res = computeEffectiveSectorWidths({
      containerWidth: 900,
      hasLeft: true,
      hasRight: true,
      leftWidth: 450,
      rightWidth: 500,
    });
    expect(res.left).not.toBeNull();
    expect(res.right).not.toBeNull();
    expect((res.left ?? 0) + (res.right ?? 0)).toBeLessThanOrEqual(
      900 - res.minWorkbench,
    );
    expect(res.left ?? 0).toBeGreaterThanOrEqual(LEFT_SIDEBAR_MIN_WIDTH);
    expect(res.right ?? 0).toBeGreaterThanOrEqual(RIGHT_PANEL_MIN_WIDTH);
  });
});

describe("useResizableSectors hook", () => {
  beforeEach(() => {
    window.localStorage.clear();
    vi.restoreAllMocks();
  });

  it("drags left and right sectors in LTR, persists on release, and resets on double click", () => {
    const containerRef = { current: createMockElement(1280) };
    const leftRef = { current: createMockElement(LEFT_SIDEBAR_DEFAULT_WIDTH) };
    const rightRef = { current: createMockElement(RIGHT_PANEL_DEFAULT_WIDTH) };

    const { result } = renderHook(() =>
      useResizableSectors({
        containerRef,
        leftRef,
        rightRef,
        hasLeft: true,
        hasRight: true,
        isRtl: false,
      }),
    );

    expect(result.current.effectiveLeftWidth).toBeNull();
    expect(result.current.effectiveRightWidth).toBeNull();

    // Drag left handle right by +80px
    act(() => {
      result.current.handleResizePointerDown("left", {
        button: 0,
        clientX: 260,
        preventDefault: vi.fn(),
        stopPropagation: vi.fn(),
      } as unknown as React.PointerEvent<HTMLDivElement>);
    });
    expect(result.current.activeSide).toBe("left");

    act(() => {
      window.dispatchEvent(new PointerEvent("pointermove", { clientX: 340 }));
    });
    expect(result.current.effectiveLeftWidth).toBe(340);

    act(() => {
      window.dispatchEvent(new PointerEvent("pointerup", { clientX: 340 }));
    });
    expect(result.current.activeSide).toBeNull();
    expect(readStoredSectorWidths().left).toBe(340);

    // Drag right handle left by -60px (grows right panel by +60px)
    act(() => {
      result.current.handleResizePointerDown("right", {
        button: 0,
        clientX: 984,
        preventDefault: vi.fn(),
        stopPropagation: vi.fn(),
      } as unknown as React.PointerEvent<HTMLDivElement>);
    });

    act(() => {
      window.dispatchEvent(new PointerEvent("pointermove", { clientX: 924 }));
    });
    expect(result.current.effectiveRightWidth).toBe(
      RIGHT_PANEL_DEFAULT_WIDTH + 60,
    );

    act(() => {
      window.dispatchEvent(new PointerEvent("pointerup", { clientX: 924 }));
    });
    expect(readStoredSectorWidths()).toEqual({
      left: 340,
      right: RIGHT_PANEL_DEFAULT_WIDTH + 60,
    });

    // Reset left sector
    act(() => {
      result.current.resetSectorWidth("left");
    });
    expect(result.current.effectiveLeftWidth).toBeNull();
    expect(readStoredSectorWidths().left).toBeNull();
  });

  it("reverses drag direction in RTL", () => {
    const containerRef = { current: createMockElement(1280) };
    const leftRef = { current: createMockElement(LEFT_SIDEBAR_DEFAULT_WIDTH) };
    const rightRef = { current: createMockElement(RIGHT_PANEL_DEFAULT_WIDTH) };

    const { result } = renderHook(() =>
      useResizableSectors({
        containerRef,
        leftRef,
        rightRef,
        hasLeft: true,
        hasRight: true,
        isRtl: true,
      }),
    );

    act(() => {
      result.current.handleResizePointerDown("left", {
        button: 0,
        clientX: 1000,
        preventDefault: vi.fn(),
        stopPropagation: vi.fn(),
      } as unknown as React.PointerEvent<HTMLDivElement>);
    });

    // In RTL, left sidebar sits on the right edge, so dragging left (-50px) widens it
    act(() => {
      window.dispatchEvent(new PointerEvent("pointermove", { clientX: 950 }));
    });
    expect(result.current.effectiveLeftWidth).toBe(
      LEFT_SIDEBAR_DEFAULT_WIDTH + 50,
    );

    act(() => {
      window.dispatchEvent(new PointerEvent("pointerup", { clientX: 950 }));
    });
  });

  it("supports keyboard stepResize within bounds", () => {
    const containerRef = { current: createMockElement(1280) };
    const leftRef = { current: createMockElement(LEFT_SIDEBAR_DEFAULT_WIDTH) };
    const rightRef = { current: createMockElement(RIGHT_PANEL_DEFAULT_WIDTH) };

    const { result } = renderHook(() =>
      useResizableSectors({
        containerRef,
        leftRef,
        rightRef,
        hasLeft: true,
        hasRight: true,
      }),
    );

    act(() => {
      result.current.stepResize("left", 32);
    });
    expect(result.current.effectiveLeftWidth).toBe(
      LEFT_SIDEBAR_DEFAULT_WIDTH + 32,
    );
    expect(readStoredSectorWidths().left).toBe(LEFT_SIDEBAR_DEFAULT_WIDTH + 32);
  });
});
