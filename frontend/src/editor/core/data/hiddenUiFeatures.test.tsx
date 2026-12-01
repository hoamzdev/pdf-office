import { describe, expect, test, vi } from "vitest";
import { renderHook } from "@testing-library/react";

import { useTranslatedToolCatalog } from "@editor/data/useTranslatedToolRegistry";
import { filterToolRegistryByQuery } from "@editor/utils/toolSearch";
import { rankToolResults } from "@editor/hooks/useSuperSearch";
import { useFavoriteToolItems } from "@editor/hooks/tools/useFavoriteToolItems";
import { parseToolRoute } from "@editor/utils/urlRouting";
import type { ToolId } from "@editor/types/toolId";

vi.mock("react-i18next", () => ({
  useTranslation: () => ({
    t: (_key: string, defaultValue?: string) => defaultValue ?? _key,
  }),
}));

const HIDDEN_TOOL_IDS: ToolId[] = [
  "compare",
  "redact",
  "multiTool",
  "certSign",
  "timestampPdf",
  "addStamp",
  "sanitize",
  "flatten",
  "unlockPDFForms",
  "changePermissions",
  "getPdfInfo",
  "checkAccessibility",
  "validateSignature",
  "read",
  "changeMetadata",
  "editTableOfContents",
  "createPortfolio",
  "removeCertSign",
  "autoFormDetection",
  "automate",
  "autoRename",
  "formFill",
  "adjustContrast",
  "repair",
  "scannerImageSplit",
  "overlayPdfs",
  "replaceColor",
  "showJS",
  "devApi",
  "devFolderScanning",
  "devSsoGuide",
  "devAirgapped",
  "ocr",
];

const KEPT_TOOL_IDS: ToolId[] = [
  "pdfTextEditor",
  "merge",
  "sign",
  "addText",
  "addImage",
  "annotate",
  "addPassword",
  "watermark",
  "crop",
  "rotate",
  "autoRotate",
  "split",
  "reorganizePages",
  "scalePages",
  "addPageNumbers",
  "pageLayout",
  "bookletImposition",
  "pdfToSinglePage",
  "addAttachments",
  "extractPages",
  "extractImages",
  "removePages",
  "removeBlanks",
  "removeAnnotations",
  "removeImage",
  "removePassword",
  "compress",
  "convert",
];

describe("removed UI features", () => {
  test("hides all requested tools and categories while keeping remaining tools visible", () => {
    const { result } = renderHook(() => useTranslatedToolCatalog());
    const { allTools } = result.current;

    for (const id of HIDDEN_TOOL_IDS) {
      expect(allTools[id]?.hiddenFromToolList, `expected ${id} hidden`).toBe(
        true,
      );
    }

    for (const id of KEPT_TOOL_IDS) {
      expect(allTools[id], `expected ${id} present`).toBeDefined();
      expect(
        allTools[id]?.hiddenFromToolList,
        `expected ${id} visible`,
      ).not.toBe(true);
    }

    const visibleIds = new Set(
      filterToolRegistryByQuery(allTools, "").map(({ item: [id] }) => id),
    );
    for (const id of HIDDEN_TOOL_IDS) {
      expect(visibleIds.has(id)).toBe(false);
    }
    for (const id of KEPT_TOOL_IDS) {
      expect(visibleIds.has(id)).toBe(true);
    }

    expect(
      rankToolResults(allTools, "compare", () => {}).map((r) => r.key),
    ).not.toContain("tool:compare");
    expect(
      rankToolResults(allTools, "redact", () => {}).map((r) => r.key),
    ).not.toContain("tool:redact");

    const favorites = renderHook(() =>
      useFavoriteToolItems(["multiTool", "compare", "merge"], allTools),
    ).result.current;
    expect(favorites.map((f) => f.id)).toEqual(["merge"]);

    expect(
      parseToolRoute(allTools, { pathname: "/compare", search: "" }).toolId,
    ).toBeNull();
    expect(
      parseToolRoute(allTools, { pathname: "/merge-pdfs", search: "" }).toolId,
    ).toBe("merge");
  });
});
