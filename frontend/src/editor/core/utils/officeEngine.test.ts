import { describe, test, expect } from "vitest";
import { usesOfficeEngine } from "@editor/utils/convertUtils";
import {
  buildConvertFormData,
  convertFromApiParams,
  convertToApiParams,
} from "@editor/hooks/tools/convert/useConvertOperation";
import { defaultParameters } from "@editor/hooks/tools/convert/useConvertParameters";

describe("Stirling Office Convert switch disabled for pdf_tools", () => {
  test("never enables the legacy Stirling cloud office switch", () => {
    expect(usesOfficeEngine("pdf", "docx")).toBe(false);
    expect(usesOfficeEngine("pdf", "pptx")).toBe(false);
    expect(usesOfficeEngine("pdf", "xlsx")).toBe(false);
    expect(usesOfficeEngine("docx", "pdf")).toBe(false);
    expect(usesOfficeEngine("pdf", "md")).toBe(false);
    expect(usesOfficeEngine("pdf", "xml")).toBe(false);
    expect(usesOfficeEngine("pdf", "txt")).toBe(false);
    expect(usesOfficeEngine("pdf", "rtf")).toBe(false);
    expect(usesOfficeEngine("pdf", "png")).toBe(false);
  });

  test.each([
    ["pdf", "docx"],
    ["pdf", "pptx"],
    ["pdf", "xlsx"],
    ["pdf", "txt"],
    ["pdf", "rtf"],
    ["pdf", "md"],
    ["pdf", "xml"],
    ["md", "pdf"],
    ["docx", "pdf"],
  ])(
    "omits useStirlingOfficeConvert flag for %s to %s",
    (fromExtension, toExtension) => {
      const file = new File(["x"], `input.${fromExtension}`);
      for (const choice of [true, false]) {
        const data = buildConvertFormData(
          {
            ...defaultParameters,
            fromExtension,
            toExtension,
            useStirlingOfficeConvert: choice,
          },
          [file],
        );
        expect(data.has("useStirlingOfficeConvert")).toBe(false);
      }
    },
  );

  test("omits useStirlingOfficeConvert during automation parameter round-trip", () => {
    const parameters = {
      ...defaultParameters,
      fromExtension: "docx",
      toExtension: "pdf",
      useStirlingOfficeConvert: true,
    };
    const saved = convertToApiParams(parameters);
    expect(
      (saved as Record<string, unknown>).useStirlingOfficeConvert,
    ).toBeUndefined();
    expect(convertFromApiParams(saved)).toEqual({
      fromExtension: "docx",
      toExtension: "pdf",
    });
  });
});
