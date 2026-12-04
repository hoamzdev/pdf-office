import { describe, it, expect, vi } from "vitest";
import { render, screen, fireEvent } from "@testing-library/react";
import { SectorResizeHandle } from "@editor/components/layout/SectorResizeHandle";

describe("SectorResizeHandle", () => {
  it("renders accessible separator attributes and handles pointer, double-click, and keyboard events", () => {
    const onPointerDown = vi.fn();
    const onDoubleClick = vi.fn();
    const onStepResize = vi.fn();

    render(
      <SectorResizeHandle
        side="left"
        isDragging={false}
        currentWidth={260}
        minWidth={190}
        maxWidth={520}
        ariaLabel="Resize files sidebar"
        onPointerDown={onPointerDown}
        onDoubleClick={onDoubleClick}
        onStepResize={onStepResize}
      />,
    );

    const separator = screen.getByRole("separator", {
      name: "Resize files sidebar",
    });
    expect(separator.getAttribute("aria-orientation")).toBe("vertical");
    expect(separator.getAttribute("aria-valuenow")).toBe("260");
    expect(separator.getAttribute("aria-valuemin")).toBe("190");
    expect(separator.getAttribute("aria-valuemax")).toBe("520");

    fireEvent.pointerDown(separator, { button: 0, clientX: 260 });
    expect(onPointerDown).toHaveBeenCalledTimes(1);

    fireEvent.doubleClick(separator);
    expect(onDoubleClick).toHaveBeenCalledTimes(1);

    fireEvent.keyDown(separator, { key: "ArrowRight" });
    expect(onStepResize).toHaveBeenLastCalledWith(16);

    fireEvent.keyDown(separator, { key: "ArrowLeft", shiftKey: true });
    expect(onStepResize).toHaveBeenLastCalledWith(-48);

    fireEvent.keyDown(separator, { key: "Home" });
    expect(onDoubleClick).toHaveBeenCalledTimes(2);
  });

  it("maps right-side keyboard arrows to grow on ArrowLeft and shrink on ArrowRight", () => {
    const onStepResize = vi.fn();

    render(
      <SectorResizeHandle
        side="right"
        isDragging={true}
        currentWidth={296}
        minWidth={240}
        maxWidth={640}
        ariaLabel="Resize tools panel"
        onPointerDown={vi.fn()}
        onDoubleClick={vi.fn()}
        onStepResize={onStepResize}
      />,
    );

    const separator = screen.getByRole("separator", {
      name: "Resize tools panel",
    });
    expect(separator.getAttribute("data-dragging")).toBe("true");

    fireEvent.keyDown(separator, { key: "ArrowLeft" });
    expect(onStepResize).toHaveBeenLastCalledWith(16);

    fireEvent.keyDown(separator, { key: "ArrowRight" });
    expect(onStepResize).toHaveBeenLastCalledWith(-16);
  });
});
