import { lazy, useMemo } from "react";
import { Icon } from "@editor/ui/Icon";
import { useTranslation } from "react-i18next";
import {
  SubcategoryId,
  ToolCategoryId,
  ToolRegistry,
  RegularToolRegistry,
  SuperToolRegistry,
  LinkToolRegistry,
} from "@editor/data/toolsTaxonomy";
import { isSuperToolId, isLinkToolId, type ToolId } from "@editor/types/toolId";
import { getSynonyms } from "@editor/utils/toolSynonyms";
import { useProprietaryToolRegistry } from "@editor/data/useProprietaryToolRegistry";
import { ENDPOINTS as SPLIT_ENDPOINT_NAMES } from "@editor/constants/splitConstants";
import { CONVERT_SUPPORTED_FORMATS } from "@editor/constants/convertSupportedFornats";

export interface TranslatedToolCatalog {
  allTools: ToolRegistry;
  regularTools: RegularToolRegistry;
  superTools: SuperToolRegistry;
  linkTools: LinkToolRegistry;
}

// Hook to get the translated tool registry
export function useTranslatedToolCatalog(): TranslatedToolCatalog {
  const { t } = useTranslation();
  const proprietaryTools = useProprietaryToolRegistry();

  return useMemo(() => {
    const allTools: ToolRegistry = {
      // Proprietary tools (if any)
      ...proprietaryTools,
      // Recommended Tools in order
      pdfTextEditor: {
        icon: <Icon name="square-pen" size="1.5rem" />,
        name: t("home.pdfTextEditor.title", "PDF Text Editor"),
        component: lazy(
          () => import("@editor/tools/pdfTextEditor/PdfTextEditor"),
        ),
        description: t(
          "home.pdfTextEditor.desc",
          "Review and edit text and images in PDFs with grouped text editing and PDF regeneration",
        ),
        categoryId: ToolCategoryId.RECOMMENDED_TOOLS,
        subcategoryId: SubcategoryId.GENERAL,
        maxFiles: 1,
        endpoints: ["text-editor-pdf"],
        synonyms: getSynonyms(t, "pdfTextEditor"),
      },
      merge: {
        icon: <Icon name="copy-plus" size="1.5rem" />,
        name: t("home.merge.title", "Merge"),
        component: lazy(() => import("@editor/tools/Merge")),
        description: t(
          "home.merge.desc",
          "Merge multiple PDFs into a single document",
        ),
        categoryId: ToolCategoryId.RECOMMENDED_TOOLS,
        subcategoryId: SubcategoryId.GENERAL,
        maxFiles: -1,
        endpoints: ["merge-pdfs"],
        synonyms: getSynonyms(t, "merge"),
      },
      // Signing
      sign: {
        icon: <Icon name="signature" size="1.5rem" />,
        name: t("home.sign.title", "Sign"),
        component: lazy(() => import("@editor/tools/Sign")),
        description: t(
          "home.sign.desc",
          "Adds signature to PDF by drawing, text or image",
        ),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.SIGNING,
        endpoints: ["sign"],
        synonyms: getSynonyms(t, "sign"),
      },
      addText: {
        icon: <Icon name="type" size="1.5rem" />,
        name: t("home.addText.title", "Add Text"),
        component: lazy(() => import("@editor/tools/AddText")),
        description: t(
          "home.addText.desc",
          "Add custom text anywhere in your PDF",
        ),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.GENERAL,
        endpoints: ["sign"],
        synonyms: getSynonyms(t, "addText"),
      },
      addImage: {
        icon: <Icon name="image" size="1.5rem" />,
        name: t("home.addImage.title", "Add Image"),
        component: lazy(() => import("@editor/tools/AddImage")),
        description: t("home.addImage.desc", "Add images anywhere in your PDF"),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.GENERAL,
        endpoints: ["add-image"],
        synonyms: getSynonyms(t, "addImage"),
      },
      annotate: {
        icon: <Icon name="pencil" size="1.5rem" />,
        name: t("home.annotate.title", "Annotate"),
        component: lazy(() => import("@editor/tools/Annotate")),
        description: t(
          "home.annotate.desc",
          "Highlight, draw, add notes, and shapes directly in the viewer",
        ),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.GENERAL,
        workbench: "viewer",
        endpoints: ["view-pdf"],
        synonyms: getSynonyms(t, "annotate"),
      },

      // Document Security

      addPassword: {
        icon: <Icon name="password" size="1.5rem" />,
        name: t("home.addPassword.title", "Add Password"),
        component: lazy(() => import("@editor/tools/AddPassword")),
        description: t(
          "home.addPassword.desc",
          "Add password protection and restrictions to PDF files",
        ),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.DOCUMENT_SECURITY,
        maxFiles: -1,
        endpoints: ["add-password"],
        synonyms: getSynonyms(t, "addPassword"),
      },
      watermark: {
        icon: <Icon name="watermark" size="1.5rem" />,
        name: t("home.watermark.title", "Add Watermark"),
        component: lazy(() => import("@editor/tools/AddWatermark")),
        maxFiles: -1,
        description: t(
          "home.watermark.desc",
          "Add a custom watermark to your PDF document.",
        ),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.DOCUMENT_SECURITY,
        endpoints: ["add-watermark"],
        synonyms: getSynonyms(t, "watermark"),
      },

      // Document Review

      read: {
        hiddenFromToolList: true,
        icon: <Icon name="file-text" size="1.5rem" />,
        name: t("home.read.title", "Read"),
        component: null,
        workbench: "viewer",
        description: t(
          "home.read.desc",
          "View and annotate PDFs. Highlight text, draw, or insert comments for review and collaboration.",
        ),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.DOCUMENT_REVIEW,
        endpoints: ["view-pdf"],
        synonyms: getSynonyms(t, "read"),
      },
      // Page Formatting

      crop: {
        icon: <Icon name="crop" size="1.5rem" />,
        name: t("home.crop.title", "Crop PDF"),
        component: lazy(() => import("@editor/tools/Crop")),
        description: t(
          "home.crop.desc",
          "Crop a PDF to reduce its size (maintains text!)",
        ),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.PAGE_FORMATTING,
        maxFiles: -1,
        endpoints: ["crop"],
      },
      rotate: {
        icon: <Icon name="rotate-cw" size="1.5rem" />,
        name: t("home.rotate.title", "Rotate"),
        component: lazy(() => import("@editor/tools/Rotate")),
        description: t("home.rotate.desc", "Easily rotate your PDFs."),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.PAGE_FORMATTING,
        maxFiles: -1,
        endpoints: ["rotate-pdf"],
        synonyms: getSynonyms(t, "rotate"),
      },
      autoRotate: {
        icon: <Icon name="rotate-cw-square" size="1.5rem" />,
        name: t("home.autoRotate.title", "Auto Rotate"),
        component: lazy(() => import("@editor/tools/AutoRotate")),
        description: t(
          "home.autoRotate.desc",
          "Detect each page's orientation and rotate it upright automatically.",
        ),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.PAGE_FORMATTING,
        maxFiles: -1,
        endpoints: ["auto-rotate-pdf"],
        synonyms: getSynonyms(t, "autoRotate"),
      },
      split: {
        icon: <Icon name="scissors" size="1.5rem" />,
        name: t("home.split.title", "Split"),
        component: lazy(() => import("@editor/tools/Split")),
        description: t("home.split.desc", "Split PDFs into multiple documents"),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.PAGE_FORMATTING,
        endpoints: Array.from(new Set(Object.values(SPLIT_ENDPOINT_NAMES))),
        synonyms: getSynonyms(t, "split"),
      },
      reorganizePages: {
        icon: <Icon name="move-item-down" size="1.5rem" />,
        name: t("home.reorganizePages.title", "Reorganize Pages"),
        component: lazy(() => import("@editor/tools/ReorganizePages")),
        description: t(
          "home.reorganizePages.desc",
          "Rearrange, duplicate, or delete PDF pages with visual drag-and-drop control.",
        ),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.PAGE_FORMATTING,
        endpoints: ["rearrange-pages"],
        synonyms: getSynonyms(t, "reorganizePages"),
      },
      scalePages: {
        icon: <Icon name="scan" size="1.5rem" />,
        name: t("home.scalePages.title", "Adjust page size/scale"),
        component: lazy(() => import("@editor/tools/AdjustPageScale")),
        description: t(
          "home.scalePages.desc",
          "Change the size/scale of a page and/or its contents.",
        ),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.PAGE_FORMATTING,
        maxFiles: -1,
        endpoints: ["scale-pages"],
        synonyms: getSynonyms(t, "scalePages"),
      },
      addPageNumbers: {
        icon: <Icon name="file-digit" size="1.5rem" />,
        name: t("home.addPageNumbers.title", "Add Page Numbers"),
        component: lazy(() => import("@editor/tools/AddPageNumbers")),
        description: t(
          "home.addPageNumbers.desc",
          "Add Page numbers throughout a document in a set location",
        ),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.PAGE_FORMATTING,
        maxFiles: -1,
        endpoints: ["add-page-numbers"],
        synonyms: getSynonyms(t, "addPageNumbers"),
      },
      pageLayout: {
        icon: <Icon name="layout-dashboard" size="1.5rem" />,
        name: t("home.pageLayout.title", "Multi-Page Layout"),
        component: lazy(() => import("@editor/tools/PageLayout")),
        description: t(
          "home.pageLayout.desc",
          "Merge multiple pages of a PDF document into a single page",
        ),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.PAGE_FORMATTING,
        maxFiles: -1,
        endpoints: ["multi-page-layout"],
        synonyms: getSynonyms(t, "pageLayout"),
      },
      bookletImposition: {
        icon: <Icon name="book-open" size="1.5rem" />,
        name: t("home.bookletImposition.title", "Booklet Imposition"),
        component: lazy(() => import("@editor/tools/BookletImposition")),
        description: t(
          "home.bookletImposition.desc",
          "Create booklets with proper page ordering and multi-page layout for printing and binding",
        ),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.PAGE_FORMATTING,
        endpoints: ["booklet-imposition"],
      },
      pdfToSinglePage: {
        icon: <Icon name="single-page" size="1.5rem" />,
        name: t("home.pdfToSinglePage.title", "PDF to Single Large Page"),
        component: lazy(() => import("@editor/tools/SingleLargePage")),
        description: t(
          "home.pdfToSinglePage.desc",
          "Merges all PDF pages into one large single page",
        ),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.PAGE_FORMATTING,
        maxFiles: -1,
        endpoints: ["pdf-to-single-page"],
        synonyms: getSynonyms(t, "pdfToSinglePage"),
      },
      addAttachments: {
        icon: <Icon name="paperclip" size="1.5rem" />,
        name: t("home.addAttachments.title", "Manage Attachments"),
        component: lazy(() => import("@editor/tools/AddAttachments")),
        description: t(
          "home.addAttachments.desc",
          "View, add, extract, rename, or delete embedded PDF attachments",
        ),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.PAGE_FORMATTING,
        synonyms: getSynonyms(t, "addAttachments"),
        maxFiles: 1,
        endpoints: [
          "add-attachments",
          "batch-process-attachments",
          "list-attachments",
          "extract-single-attachment",
        ],
      },

      // Extraction

      extractPages: {
        icon: <Icon name="upload" size="1.5rem" />,
        name: t("home.extractPages.title", "Extract Pages"),
        component: lazy(() => import("@editor/tools/ExtractPages")),
        description: t(
          "home.extractPages.desc",
          "Extract specific pages from a PDF document",
        ),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.EXTRACTION,
        synonyms: getSynonyms(t, "extractPages"),
        endpoints: ["rearrange-pages"],
      },
      extractImages: {
        icon: <Icon name="images" size="1.5rem" />,
        name: t("home.extractImages.title", "Extract Images"),
        component: lazy(() => import("@editor/tools/ExtractImages")),
        description: t(
          "home.extractImages.desc",
          "Extract images from PDF documents",
        ),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.EXTRACTION,
        maxFiles: -1,
        endpoints: ["extract-images"],
        synonyms: getSynonyms(t, "extractImages"),
      },

      // Removal

      removePages: {
        icon: <Icon name="trash" size="1.5rem" />,
        name: t("home.removePages.title", "Remove Pages"),
        component: lazy(() => import("@editor/tools/RemovePages")),
        description: t(
          "home.removePages.desc",
          "Remove specific pages from a PDF document",
        ),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.REMOVAL,
        maxFiles: 1,
        endpoints: ["remove-pages"],
        synonyms: getSynonyms(t, "removePages"),
      },
      removeBlanks: {
        icon: <Icon name="file-x" size="1.5rem" />,
        name: t("home.removeBlanks.title", "Remove Blank Pages"),
        component: lazy(() => import("@editor/tools/RemoveBlanks")),
        description: t(
          "home.removeBlanks.desc",
          "Remove blank pages from PDF documents",
        ),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.REMOVAL,
        maxFiles: 1,
        endpoints: ["remove-blanks"],
        synonyms: getSynonyms(t, "removeBlanks"),
      },
      removeAnnotations: {
        icon: <Icon name="annotation-off" size="1.5rem" />,
        name: t("home.removeAnnotations.title", "Remove Annotations"),
        component: lazy(() => import("@editor/tools/RemoveAnnotations")),
        description: t(
          "home.removeAnnotations.desc",
          "Remove annotations and comments from PDF documents",
        ),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.REMOVAL,
        maxFiles: -1,
        endpoints: ["remove-annotations"],
        synonyms: getSynonyms(t, "removeAnnotations"),
      },
      removeImage: {
        icon: <Icon name="remove-selection" size="1.5rem" />,
        name: t("home.removeImage.title", "Remove Images"),
        component: lazy(() => import("@editor/tools/RemoveImage")),
        description: t(
          "home.removeImage.desc",
          "Remove all images from a PDF document",
        ),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.REMOVAL,
        maxFiles: -1,
        endpoints: ["remove-image-pdf"],
        synonyms: getSynonyms(t, "removeImage"),
      },
      removePassword: {
        icon: <Icon name="lock-open-password" size="1.5rem" />,
        name: t("removePassword.title", "Remove Password"),
        component: lazy(() => import("@editor/tools/RemovePassword")),
        description: t(
          "home.removePassword.desc",
          "Remove the opening password, permissions password, or both.",
        ),
        categoryId: ToolCategoryId.STANDARD_TOOLS,
        subcategoryId: SubcategoryId.REMOVAL,
        endpoints: ["remove-password"],
        maxFiles: -1,
        synonyms: getSynonyms(t, "removePassword"),
      },

      compress: {
        icon: <Icon name="shrink" size="1.5rem" />,
        name: t("home.compress.title", "Compress"),
        component: lazy(() => import("@editor/tools/Compress")),
        description: t(
          "home.compress.desc",
          "Compress PDFs to reduce their file size.",
        ),
        categoryId: ToolCategoryId.RECOMMENDED_TOOLS,
        subcategoryId: SubcategoryId.GENERAL,
        maxFiles: -1,
        endpoints: ["compress-pdf"],
        synonyms: getSynonyms(t, "compress"),
      },
      convert: {
        icon: <Icon name="file-convert" size="1.5rem" />,
        name: t("home.convert.title", "Convert"),
        component: lazy(() => import("@editor/tools/Convert")),
        description: t(
          "home.convert.desc",
          "Convert files to and from PDF format",
        ),
        categoryId: ToolCategoryId.RECOMMENDED_TOOLS,
        subcategoryId: SubcategoryId.GENERAL,
        maxFiles: -1,
        supportedFormats: CONVERT_SUPPORTED_FORMATS,
        endpoints: [
          "file-to-pdf",
          "img-to-pdf",
          "pdf-to-img",
          "pdf-to-text",
          "pdf-to-rtf",
          "pdf-to-word",
          "pdf-to-presentation",
          "pdf-to-csv",
          "pdf-to-xlsx",
          "pdf-to-markdown",
          "pdf-to-xml",
          "svg-to-pdf",
          "markdown-to-pdf",
          "cbz-to-pdf",
          "pdf-to-cbz",
        ],
        synonyms: getSynonyms(t, "convert"),
      },
    };

    const regularTools = {} as RegularToolRegistry;
    const superTools = {} as SuperToolRegistry;
    const linkTools = {} as LinkToolRegistry;

    Object.entries(allTools).forEach(([key, entry]) => {
      const toolId = key as ToolId;
      if (isSuperToolId(toolId)) {
        superTools[toolId] = entry;
      } else if (isLinkToolId(toolId)) {
        (linkTools as Record<string, ToolRegistry[ToolId]>)[toolId] = entry;
      } else {
        regularTools[toolId] = entry;
      }
    });

    return {
      allTools,
      regularTools,
      superTools,
      linkTools,
    };
  }, [t, proprietaryTools]);
}
