import { ToolId } from "@editor/types/toolId";

// Map URL paths to tool keys (multiple URLs can map to same tool)
export const URL_TO_TOOL_MAP: Record<string, ToolId> = {
  // Basic tools - standard patterns
  "/split": "split",
  "/split-pdfs": "split",
  "/merge": "merge",
  "/merge-pdfs": "merge",
  "/compress": "compress",
  "/compress-pdf": "compress",
  "/rotate": "rotate",
  "/rotate-pdf": "rotate",
  "/repair": "repair",
  "/crop": "crop",

  // Convert tool and all its variants
  "/convert": "convert",
  "/convert-pdf": "convert",
  "/file-to-pdf": "convert",
  "/eml-to-pdf": "convert",
  "/html-to-pdf": "convert",
  "/markdown-to-pdf": "convert",
  "/pdf-to-csv": "convert",
  "/pdf-to-xlsx": "convert",
  "/pdf-to-img": "convert",
  "/pdf-to-markdown": "convert",
  "/pdf-to-pdfa": "convert",
  "/pdf-to-word": "convert",
  "/pdf-to-xml": "convert",
  "/cbr-to-pdf": "convert",
  "/pdf-to-cbr": "convert",
  "/cbz-to-pdf": "convert",
  "/pdf-to-cbz": "convert",

  // Security tools
  "/add-password": "addPassword",
  "/remove-password": "removePassword",
  "/change-permissions": "changePermissions",
  "/cert-sign": "certSign",
  "/manage-signatures": "certSign",

  // Content manipulation
  "/watermark": "watermark",
  "/add-watermark": "watermark",
  "/add-image": "addImage",
  "/add-page-numbers": "addPageNumbers",
  "/redact": "redact",

  // Page manipulation
  "/remove-pages": "removePages",
  "/remove-blanks": "removeBlanks",
  "/extract-pages": "extractPages",
  "/reorganize-pages": "reorganizePages",
  "/single-large-page": "pdfToSinglePage",
  "/page-layout": "pageLayout",
  "/scale-pages": "scalePages",
  "/booklet-imposition": "bookletImposition",

  // Splitting tools
  "/auto-split-pdf": "split",
  "/auto-size-split-pdf": "split",

  // Annotation and content removal
  "/annotations": "annotate",
  "/annotate": "annotate",
  "/remove-annotations": "removeAnnotations",
  "/remove-image": "removeImage",

  // Image and visual tools
  "/extract-images": "extractImages",

  // Metadata and info
  "/add-attachments": "addAttachments",

  // Advanced tools
  "/edit-table-of-contents": "editTableOfContents",
  "/multi-tool": "multiTool",

  // Special/utility tools
  "/read": "read",
  "/automate": "automate",
  "/sign": "sign",
  "/add-text": "addText",
  "/pdf-text-editor": "pdfTextEditor",

  // Legacy URL mappings from sitemap
  "/pdf-organizer": "reorganizePages",
  "/multi-page-layout": "pageLayout",
  "/extract-page": "extractPages",
  "/pdf-to-single-page": "pdfToSinglePage",
  "/img-to-pdf": "convert",
  "/pdf-to-presentation": "convert",
  "/pdf-to-text": "convert",
  "/pdf-to-html": "convert",
  "/auto-redact": "redact",
  "/view-pdf": "read",
  "/remove-image-pdf": "removeImage",
  "/pipeline": "automate",
  "/split-by-size-or-count": "split",
  "/split-pdf-by-sections": "split",
  "/split-pdf-by-chapters": "split",
};
