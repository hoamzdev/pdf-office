import { MantineProvider } from "@mantine/core";
import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { ScanHint } from "@editor/tools/pdfTextEditor/components/ScanHint";
import type { PageSnapshot } from "@editor/tools/pdfTextEditor/types";

function scanPage(hasText = false): PageSnapshot {
  return {
    width: 600,
    height: 800,
    runs: hasText ? [{ id: "ocr-text" }] : [],
    images: [{ bounds: { x: 0, y: 0, width: 600, height: 800 } }],
  } as PageSnapshot;
}

describe("scan hint", () => {
  it("shows scan notice without OCR button when page has no text", () => {
    render(
      <MantineProvider env="test">
        <ScanHint pages={[scanPage()]} />
      </MantineProvider>,
    );
    expect(screen.getByTestId("pdf-editor-scan-hint")).toBeVisible();
    expect(
      screen.queryByTestId("pdf-editor-scan-hint-ocr"),
    ).not.toBeInTheDocument();
  });

  it("does not render for a page that already has text", () => {
    render(
      <MantineProvider env="test">
        <ScanHint pages={[scanPage(true)]} />
      </MantineProvider>,
    );
    expect(
      screen.queryByTestId("pdf-editor-scan-hint"),
    ).not.toBeInTheDocument();
  });
});
