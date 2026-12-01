import { beforeEach, describe, expect, test, vi } from "vitest";
import { convertProcessor } from "@editor/hooks/tools/convert/useConvertOperation";
import { defaultParameters } from "@editor/hooks/tools/convert/useConvertParameters";

const api = vi.hoisted(() => ({ post: vi.fn() }));
vi.mock("@editor/services/apiClient", () => ({
  default: {
    post: api.post,
    get: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
    interceptors: { response: { use: vi.fn() } },
  },
}));

const CONVERSION_ROUTES = [
  ["pdf", "docx", "pdf/word", "pdf-to-word"],
  ["pdf", "pptx", "pdf/presentation", "pdf-to-presentation"],
  ["pdf", "txt", "pdf/text", "pdf-to-text"],
  ["pdf", "rtf", "pdf/text", "pdf-to-rtf"],
  ["pdf", "xlsx", "pdf/xlsx", "pdf-to-xlsx"],
  ["pdf", "md", "pdf/markdown", "pdf-to-markdown"],
  ["pdf", "xml", "pdf/xml", "pdf-to-xml"],
  ["docx", "pdf", "file/pdf", "file-to-pdf"],
  ["doc", "pdf", "file/pdf", "file-to-pdf"],
  ["odt", "pdf", "file/pdf", "file-to-pdf"],
  ["xlsx", "pdf", "file/pdf", "file-to-pdf"],
  ["xls", "pdf", "file/pdf", "file-to-pdf"],
  ["ods", "pdf", "file/pdf", "file-to-pdf"],
  ["pptx", "pdf", "file/pdf", "file-to-pdf"],
  ["ppt", "pdf", "file/pdf", "file-to-pdf"],
  ["odp", "pdf", "file/pdf", "file-to-pdf"],
  ["rtf", "pdf", "file/pdf", "file-to-pdf"],
  ["txt", "pdf", "file/pdf", "file-to-pdf"],
  ["csv", "pdf", "file/pdf", "file-to-pdf"],
  ["md", "pdf", "markdown/pdf", "markdown-to-pdf"],
];

beforeEach(() => {
  api.post
    .mockReset()
    .mockResolvedValue({ data: new Blob(["converted"]), headers: {} });
});

describe("conversion batch routing", () => {
  test.each(CONVERSION_ROUTES)(
    "%s to %s processes each input through %s",
    async (fromExtension, toExtension, path, endpointName) => {
      const parameters = {
        ...defaultParameters,
        fromExtension,
        toExtension,
      };
      const files = ["first", "second"].map(
        (name) =>
          new File([name], `${name}.${fromExtension.replace("file-", "")}`),
      );

      const result = await convertProcessor(parameters, files);

      expect(result.files).toHaveLength(2);
      expect(api.post).toHaveBeenCalledTimes(2);
      for (let index = 0; index < files.length; index++) {
        const [url, form, config] = api.post.mock.calls[index];
        expect(url).toBe(`/api/v1/convert/${path}`);
        expect(config.endpointName).toBe(endpointName);
        expect(form.getAll("fileInput")).toEqual([files[index]]);
      }
    },
  );
});

test("mixed uploads use their own endpoint and retain existing PDFs", async () => {
  const types = ["docx", "png", "md", "svg", "cbz", "pdf"];
  const files = types.map((type) => new File([type], `input.${type}`));
  const result = await convertProcessor(
    {
      ...defaultParameters,
      fromExtension: "any",
      toExtension: "pdf",
      isSmartDetection: true,
      smartDetectionType: "mixed",
    },
    files,
  );

  expect(result.files).toHaveLength(files.length);
  expect(result.files.at(-1)).toBe(files.at(-1));
  const routes = [
    ["file/pdf", "file-to-pdf"],
    ["img/pdf", "img-to-pdf"],
    ["markdown/pdf", "markdown-to-pdf"],
    ["svg/pdf", "svg-to-pdf"],
    ["cbz/pdf", "cbz-to-pdf"],
  ];
  expect(api.post).toHaveBeenCalledTimes(routes.length);
  routes.forEach(([route, name], index) => {
    const [url, form, config] = api.post.mock.calls[index];
    expect(url).toBe(`/api/v1/convert/${route}`);
    expect(form.getAll("fileInput")).toEqual([files[index]]);
    expect(config.endpointName).toBe(name);
  });
});

test.each([
  ["pdf", "png"],
  ["pdf", "csv"],
  ["pdf", "cbz"],
  ["svg", "pdf"],
  ["cbz", "pdf"],
])("%s to %s processes every upload", async (fromExtension, toExtension) => {
  await convertProcessor(
    {
      ...defaultParameters,
      fromExtension,
      toExtension,
      imageOptions: { ...defaultParameters.imageOptions, combineImages: false },
    },
    [
      new File(["x"], `one.${fromExtension}`),
      new File(["y"], `two.${fromExtension}`),
    ],
  );
  expect(api.post).toHaveBeenCalledTimes(2);
  for (const [, form] of api.post.mock.calls) {
    expect(form.getAll("fileInput")).toHaveLength(1);
  }
});

test.each(["png", "image", "svg"])(
  "%s keeps combined-image requests",
  async (fromExtension) => {
    const files = [new File(["one"], "one.png"), new File(["two"], "two.png")];
    await convertProcessor(
      {
        ...defaultParameters,
        fromExtension,
        toExtension: "pdf",
        imageOptions: {
          ...defaultParameters.imageOptions,
          combineImages: true,
        },
      },
      files,
    );
    expect(api.post).toHaveBeenCalledTimes(1);
    expect(api.post.mock.calls[0][1].getAll("fileInput")).toEqual(files);
  },
);

test.each([false, true])(
  "generic single uploads route by filename with smart detection %s",
  async (isSmartDetection) => {
    const file = new File(["# Heading"], "readme.md");
    await convertProcessor(
      {
        ...defaultParameters,
        fromExtension: "any",
        toExtension: "pdf",
        isSmartDetection,
        smartDetectionType: isSmartDetection ? "mixed" : "none",
      },
      [file],
    );
    expect(api.post).toHaveBeenCalledTimes(1);
    const [url, , config] = api.post.mock.calls[0];
    expect(url).toBe("/api/v1/convert/markdown/pdf");
    expect(config.endpointName).toBe("markdown-to-pdf");
  },
);
