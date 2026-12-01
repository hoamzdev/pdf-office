package com.hoamzdev.pdf_tools.pdf.service;

import java.awt.Color;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.hoamzdev.pdf_tools.common.exception.PdfException;
import com.hoamzdev.pdf_tools.pdf.support.PageSelectionParser;
import com.hoamzdev.pdf_tools.pdf.support.PdfDocumentLoader;
import com.hoamzdev.pdf_tools.pdf.support.PdfResponseFactory;
import com.hoamzdev.pdf_tools.pdf.support.UploadValidator;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.multipdf.LayerUtility;
import org.apache.pdfbox.multipdf.PDFMergerUtility;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageXYZDestination;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm;
import org.apache.pdfbox.pdmodel.interactive.form.PDField;
import org.apache.pdfbox.pdmodel.interactive.form.PDSignatureField;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.util.Matrix;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class PdfPageService {
    private final PdfDocumentLoader loader;
    private final UploadValidator validator;
    private final PageSelectionParser pageParser;

    public PdfPageService(PdfDocumentLoader loader, UploadValidator validator, PageSelectionParser pageParser) {
        this.loader = loader;
        this.validator = validator;
        this.pageParser = pageParser;
    }

    public byte[] mergePdfs(
            List<MultipartFile> files,
            String sortType,
            Boolean removeCertSign,
            Boolean generateToc) {
        validator.validatePdfs(files);
        List<LoadedInput> loaded = new ArrayList<>(files.size());
        try {
            for (int i = 0; i < files.size(); i++) {
                MultipartFile file = files.get(i);
                PDDocument doc = loader.open(file);
                loaded.add(new LoadedInput(i, file.getOriginalFilename(), doc));
            }
            sortInputs(loaded, sortType);

            boolean stripSignatures = Boolean.TRUE.equals(removeCertSign);
            boolean createToc = Boolean.TRUE.equals(generateToc);

            try (PDDocument merged = new PDDocument()) {
                PDFMergerUtility merger = new PDFMergerUtility();
                List<TocEntry> tocEntries = new ArrayList<>();
                int currentPageIndex = 0;

                for (LoadedInput input : loaded) {
                    if (stripSignatures) {
                        stripSignatureFields(input.document());
                    }
                    int count = input.document().getNumberOfPages();
                    if (createToc && count > 0) {
                        String title = PdfResponseFactory.baseName(input.filename(), "Document " + (input.index() + 1));
                        tocEntries.add(new TocEntry(title, currentPageIndex));
                    }
                    merger.appendDocument(merged, input.document());
                    currentPageIndex += count;
                }

                if (createToc && !tocEntries.isEmpty()) {
                    PDDocumentOutline outline = new PDDocumentOutline();
                    merged.getDocumentCatalog().setDocumentOutline(outline);
                    for (TocEntry entry : tocEntries) {
                        PDPage page = merged.getPage(entry.pageIndex());
                        PDPageXYZDestination dest = new PDPageXYZDestination();
                        dest.setPage(page);
                        PDOutlineItem item = new PDOutlineItem();
                        item.setTitle(entry.title());
                        item.setDestination(dest);
                        outline.addLast(item);
                    }
                    outline.openNode();
                }

                return loader.saveToBytes(merged);
            }
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("merge_failed", "Failed to merge PDF documents.", ex);
        } finally {
            for (LoadedInput input : loaded) {
                closeQuietly(input.document());
            }
        }
    }

    public byte[] rearrangePages(MultipartFile file, String customMode, String pageNumbers) {
        try (PDDocument src = loader.open(file); PDDocument out = new PDDocument()) {
            loader.checkPermissions(src, true, true);
            List<Integer> order = pageParser.resolveRearrangement(customMode, pageNumbers, src.getNumberOfPages());
            for (int oneBased : order) {
                out.importPage(src.getPage(oneBased - 1));
            }
            return loader.saveToBytes(out);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("rearrange_failed", "Failed to rearrange PDF pages.", ex);
        }
    }

    public byte[] removePages(MultipartFile file, String pageNumbers) {
        if (pageNumbers == null || pageNumbers.isBlank()) {
            throw PdfException.badRequest("missing_page_numbers", "pageNumbers is required.");
        }
        try (PDDocument src = loader.open(file); PDDocument out = new PDDocument()) {
            loader.checkPermissions(src, true, true);
            int total = src.getNumberOfPages();
            Set<Integer> toRemove = new HashSet<>(pageParser.parseSelection(pageNumbers, total));
            for (int p = 1; p <= total; p++) {
                if (!toRemove.contains(p)) {
                    out.importPage(src.getPage(p - 1));
                }
            }
            if (out.getNumberOfPages() == 0) {
                throw PdfException.badRequest("cannot_remove_all_pages", "Cannot remove all pages from the document.");
            }
            return loader.saveToBytes(out);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("remove_pages_failed", "Failed to remove PDF pages.", ex);
        }
    }

    public byte[] rotatePages(MultipartFile file, int angle, String pageNumbers) {
        if (angle % 90 != 0) {
            throw PdfException.badRequest("invalid_angle", "Rotation angle must be a multiple of 90 degrees.");
        }
        int normalizedAngle = ((angle % 360) + 360) % 360;
        try (PDDocument doc = loader.open(file)) {
            loader.checkPermissions(doc, true, true);
            List<Integer> targets = pageParser.parseSelection(pageNumbers, doc.getNumberOfPages());
            Set<Integer> targetSet = new HashSet<>(targets);
            for (int p = 1; p <= doc.getNumberOfPages(); p++) {
                if (targetSet.contains(p)) {
                    PDPage page = doc.getPage(p - 1);
                    page.setRotation((page.getRotation() + normalizedAngle) % 360);
                }
            }
            return loader.saveToBytes(doc);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("rotate_failed", "Failed to rotate PDF pages.", ex);
        }
    }

    public byte[] cropPages(
            MultipartFile file,
            Boolean autoCrop,
            String pageNumbers,
            Float x,
            Float y,
            Float width,
            Float height,
            Boolean removeDataOutsideCrop) {
        boolean isAuto = Boolean.TRUE.equals(autoCrop);
        if (!isAuto && (x == null || y == null || width == null || height == null
                || !Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(width) || !Float.isFinite(height)
                || width <= 0 || height <= 0)) {
            throw PdfException.badRequest("invalid_crop_bounds",
                    "Manual crop requires x, y, positive width, and positive height.");
        }
        try (PDDocument doc = loader.open(file)) {
            loader.checkPermissions(doc, true, true);
            Set<Integer> targetSet = new HashSet<>(pageParser.parseSelection(pageNumbers, doc.getNumberOfPages()));
            if (Boolean.TRUE.equals(removeDataOutsideCrop)) {
                PDAcroForm form = doc.getDocumentCatalog().getAcroForm();
                if (form != null) {
                    if (form.hasXFA()) {
                        throw PdfException.unprocessable("crop_xfa_not_supported",
                                "Remove XFA forms before permanently cropping document content.");
                    }
                    form.flatten();
                    doc.getDocumentCatalog().setAcroForm(null);
                }
            }
            PDFRenderer renderer = isAuto ? new PDFRenderer(doc) : null;

            for (int p = 1; p <= doc.getNumberOfPages(); p++) {
                if (!targetSet.contains(p)) {
                    continue;
                }
                PDPage page = doc.getPage(p - 1);
                PDRectangle baseBox = page.getCropBox() != null ? page.getCropBox() : page.getMediaBox();
                PDRectangle cropRect;
                if (isAuto) {
                    cropRect = detectContentBoundingBox(renderer, page, p - 1);
                } else {
                    float llx = Math.max(baseBox.getLowerLeftX(), baseBox.getLowerLeftX() + x);
                    float lly = Math.max(baseBox.getLowerLeftY(), baseBox.getLowerLeftY() + y);
                    float urx = Math.min(baseBox.getUpperRightX(), llx + width);
                    float ury = Math.min(baseBox.getUpperRightY(), lly + height);
                    if (urx <= llx || ury <= lly) {
                        throw PdfException.badRequest("invalid_crop_bounds", "Crop rectangle is outside page bounds.");
                    }
                    cropRect = new PDRectangle(llx, lly, urx - llx, ury - lly);
                }
                page.setCropBox(cropRect);
                if (Boolean.TRUE.equals(removeDataOutsideCrop)) {
                    stripContentOutsideCrop(doc, page);
                }
            }
            return loader.saveToBytes(doc);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("crop_failed", "Failed to crop PDF pages.", ex);
        }
    }

    public byte[] scalePages(
            MultipartFile file,
            Float scaleFactor,
            String pageSize,
            String orientation,
            Float customWidth,
            Float customHeight,
            String customUnit) {
        float factor = (scaleFactor == null || scaleFactor <= 0f) ? 1.0f : scaleFactor;
        try (PDDocument src = loader.open(file); PDDocument out = new PDDocument()) {
            loader.checkPermissions(src, true, true);
            LayerUtility layerUtility = new LayerUtility(out);

            for (int i = 0; i < src.getNumberOfPages(); i++) {
                PDPage srcPage = src.getPage(i);
                PDRectangle srcBox = effectiveRotatedBox(srcPage);
                PDRectangle targetBox = resolveTargetBox(
                        srcBox, pageSize, orientation, customWidth, customHeight, customUnit);

                PDPage newPage = new PDPage(targetBox);
                out.addPage(newPage);
                PDFormXObject form = layerUtility.importPageAsForm(src, i);

                float contentW = srcBox.getWidth();
                float contentH = srcBox.getHeight();
                float fitScale = Math.min(targetBox.getWidth() / contentW, targetBox.getHeight() / contentH);
                float totalScale = fitScale * factor;

                float drawnW = contentW * totalScale;
                float drawnH = contentH * totalScale;
                float offsetX = (targetBox.getWidth() - drawnW) / 2f;
                float offsetY = (targetBox.getHeight() - drawnH) / 2f;

                try (PDPageContentStream cs = new PDPageContentStream(out, newPage)) {
                    cs.saveGraphicsState();
                    AffineTransform at = buildVisualPageTransform(
                            srcPage, offsetX, offsetY, totalScale, srcBox);
                    cs.transform(new Matrix(at));
                    cs.drawForm(form);
                    cs.restoreGraphicsState();
                }
            }
            return loader.saveToBytes(out);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("scale_failed", "Failed to scale PDF pages.", ex);
        }
    }

    public byte[] createPageLayout(
            MultipartFile file,
            String mode,
            Integer pagesPerSheet,
            Integer rows,
            Integer cols,
            String orientation,
            String arrangement,
            String readingDirection,
            Float innerMargin,
            Float topMargin,
            Float bottomMargin,
            Float leftMargin,
            Float rightMargin,
            Boolean addBorder,
            Float borderWidth) {
        boolean custom = "CUSTOM".equalsIgnoreCase(mode);
        int perSheet = pagesPerSheet == null ? 2 : pagesPerSheet;
        int gridCols;
        int gridRows;
        if (custom && rows != null && cols != null) {
            if (rows < 1 || cols < 1 || rows > 20 || cols > 20) {
                throw PdfException.badRequest("invalid_layout_grid", "Custom rows and cols must be between 1 and 20.");
            }
            gridRows = rows;
            gridCols = cols;
        } else {
            switch (perSheet) {
                case 2 -> {
                    boolean landscape = !"PORTRAIT".equalsIgnoreCase(orientation);
                    gridCols = landscape ? 2 : 1;
                    gridRows = landscape ? 1 : 2;
                }
                case 4 -> { gridCols = 2; gridRows = 2; }
                case 9 -> { gridCols = 3; gridRows = 3; }
                case 16 -> { gridCols = 4; gridRows = 4; }
                default -> throw PdfException.badRequest("invalid_pages_per_sheet",
                        "pagesPerSheet must be 2, 4, 9, or 16.");
            }
        }
        int capacity = Math.multiplyExact(gridCols, gridRows);
        float top = nonNegative(topMargin, 18f);
        float bottom = nonNegative(bottomMargin, 18f);
        float left = nonNegative(leftMargin, 18f);
        float right = nonNegative(rightMargin, 18f);
        float inner = nonNegative(innerMargin, 8f);
        boolean byCols = "BY_COLUMNS".equalsIgnoreCase(arrangement);
        boolean rtl = "RTL".equalsIgnoreCase(readingDirection);
        boolean drawBorder = Boolean.TRUE.equals(addBorder);
        float strokeW = (borderWidth == null || borderWidth <= 0f) ? 1f : borderWidth;

        PDRectangle baseSize = "LANDSCAPE".equalsIgnoreCase(orientation)
                ? new PDRectangle(PDRectangle.A4.getHeight(), PDRectangle.A4.getWidth())
                : PDRectangle.A4;

        try (PDDocument src = loader.open(file); PDDocument out = new PDDocument()) {
            loader.checkPermissions(src, true, true);
            LayerUtility layerUtility = new LayerUtility(out);
            int total = src.getNumberOfPages();
            float usableW = Math.max(10f, baseSize.getWidth() - left - right - inner * (gridCols - 1));
            float usableH = Math.max(10f, baseSize.getHeight() - top - bottom - inner * (gridRows - 1));
            float cellW = usableW / gridCols;
            float cellH = usableH / gridRows;

            for (int start = 0; start < total; start += capacity) {
                PDPage sheet = new PDPage(baseSize);
                out.addPage(sheet);
                try (PDPageContentStream cs = new PDPageContentStream(out, sheet)) {
                    for (int slot = 0; slot < capacity && start + slot < total; slot++) {
                        int colIdx = byCols ? slot / gridRows : slot % gridCols;
                        int rowIdx = byCols ? slot % gridRows : slot / gridCols;
                        int visualCol = rtl ? (gridCols - 1 - colIdx) : colIdx;
                        float cellX = left + visualCol * (cellW + inner);
                        float cellY = baseSize.getHeight() - top - (rowIdx + 1) * cellH - rowIdx * inner;

                        PDPage srcPage = src.getPage(start + slot);
                        PDRectangle srcBox = effectiveRotatedBox(srcPage);
                        PDFormXObject form = layerUtility.importPageAsForm(src, start + slot);
                        float scale = Math.min(cellW / srcBox.getWidth(), cellH / srcBox.getHeight());
                        float drawnW = srcBox.getWidth() * scale;
                        float drawnH = srcBox.getHeight() * scale;
                        float drawX = cellX + (cellW - drawnW) / 2f;
                        float drawY = cellY + (cellH - drawnH) / 2f;

                        cs.saveGraphicsState();
                        cs.transform(new Matrix(buildVisualPageTransform(srcPage, drawX, drawY, scale, srcBox)));
                        cs.drawForm(form);
                        cs.restoreGraphicsState();

                        if (drawBorder) {
                            cs.setLineWidth(strokeW);
                            cs.setStrokingColor(Color.DARK_GRAY);
                            cs.addRect(cellX, cellY, cellW, cellH);
                            cs.stroke();
                        }
                    }
                }
            }
            return loader.saveToBytes(out);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("layout_failed", "Failed to create multi-page layout.", ex);
        }
    }

    public byte[] imposeBooklet(
            MultipartFile file,
            Integer pagesPerSheet,
            Boolean addBorder,
            String spineLocation,
            Boolean addGutter,
            Float gutterSize,
            Boolean doubleSided,
            String duplexPass,
            Boolean flipOnShortEdge) {
        if (pagesPerSheet != null && pagesPerSheet != 2) {
            throw PdfException.badRequest("invalid_pages_per_sheet", "Booklet imposition supports pagesPerSheet=2.");
        }
        boolean border = Boolean.TRUE.equals(addBorder);
        boolean rightSpine = "RIGHT".equalsIgnoreCase(spineLocation);
        float gutter = Boolean.TRUE.equals(addGutter) ? nonNegative(gutterSize, 12f) : 0f;
        boolean isDoubleSided = doubleSided == null || doubleSided;
        String pass = (duplexPass == null || duplexPass.isBlank()) ? "BOTH" : duplexPass.trim().toUpperCase(Locale.ROOT);
        boolean shortEdge = Boolean.TRUE.equals(flipOnShortEdge);

        try (PDDocument src = loader.open(file); PDDocument out = new PDDocument()) {
            loader.checkPermissions(src, true, true);
            int total = src.getNumberOfPages();
            if (total == 0) {
                throw PdfException.badRequest("empty_pdf", "Document has no pages.");
            }
            int padded = ((total + 3) / 4) * 4;
            PDRectangle firstBox = effectiveRotatedBox(src.getPage(0));
            PDRectangle sheetSize = new PDRectangle(firstBox.getWidth() * 2f + gutter, firstBox.getHeight());
            LayerUtility layerUtility = new LayerUtility(out);

            List<int[]> sheets = new ArrayList<>();
            int left = 1;
            int right = padded;
            while (left < right) {
                // Front side: (right, left); Back side: (left+1, right-1)
                sheets.add(new int[]{right, left});
                sheets.add(new int[]{left + 1, right - 1});
                left += 2;
                right -= 2;
            }

            float halfW = (sheetSize.getWidth() - gutter) / 2f;
            float sheetH = sheetSize.getHeight();
            for (int sheetIdx = 0; sheetIdx < sheets.size(); sheetIdx++) {
                boolean isFront = (sheetIdx % 2 == 0);
                if (isDoubleSided) {
                    if ("FIRST".equals(pass) && !isFront) {
                        continue;
                    }
                    if ("SECOND".equals(pass) && isFront) {
                        continue;
                    }
                }
                int[] pair = sheets.get(sheetIdx);
                int leftPage = rightSpine ? pair[1] : pair[0];
                int rightPage = rightSpine ? pair[0] : pair[1];

                PDPage sheet = new PDPage(sheetSize);
                out.addPage(sheet);
                try (PDPageContentStream cs = new PDPageContentStream(out, sheet)) {
                    drawBookletSlot(src, layerUtility, cs, leftPage, total, 0f, 0f, halfW, sheetH, border);
                    drawBookletSlot(src, layerUtility, cs, rightPage, total, halfW + gutter, 0f, halfW, sheetH, border);
                }
                if (!isFront && shortEdge) {
                    sheet.setRotation(180);
                }
            }
            return loader.saveToBytes(out);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("booklet_failed", "Failed to create booklet imposition.", ex);
        }
    }

    public byte[] combineIntoSinglePage(MultipartFile file) {
        try (PDDocument src = loader.open(file); PDDocument out = new PDDocument()) {
            loader.checkPermissions(src, true, true);
            int total = src.getNumberOfPages();
            if (total == 0) {
                throw PdfException.badRequest("empty_pdf", "Document has no pages.");
            }
            float maxW = 0f;
            float totalH = 0f;
            List<PDRectangle> boxes = new ArrayList<>(total);
            for (int i = 0; i < total; i++) {
                PDRectangle box = effectiveRotatedBox(src.getPage(i));
                boxes.add(box);
                maxW = Math.max(maxW, box.getWidth());
                totalH += box.getHeight();
            }

            PDPage single = new PDPage(new PDRectangle(maxW, totalH));
            out.addPage(single);
            LayerUtility layerUtility = new LayerUtility(out);
            float cursorY = totalH;

            try (PDPageContentStream cs = new PDPageContentStream(out, single)) {
                for (int i = 0; i < total; i++) {
                    PDPage srcPage = src.getPage(i);
                    PDRectangle box = boxes.get(i);
                    cursorY -= box.getHeight();
                    float offsetX = (maxW - box.getWidth()) / 2f;
                    PDFormXObject form = layerUtility.importPageAsForm(src, i);
                    cs.saveGraphicsState();
                    cs.transform(new Matrix(buildVisualPageTransform(srcPage, offsetX, cursorY, 1.0f, box)));
                    cs.drawForm(form);
                    cs.restoreGraphicsState();
                }
            }
            return loader.saveToBytes(out);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("single_page_failed", "Failed to combine PDF into a single page.", ex);
        }
    }

    private void drawBookletSlot(
            PDDocument src,
            LayerUtility layerUtility,
            PDPageContentStream cs,
            int oneBasedPage,
            int totalPages,
            float slotX,
            float slotY,
            float slotW,
            float slotH,
            boolean border) throws IOException {
        if (oneBasedPage >= 1 && oneBasedPage <= totalPages) {
            PDPage srcPage = src.getPage(oneBasedPage - 1);
            PDRectangle srcBox = effectiveRotatedBox(srcPage);
            PDFormXObject form = layerUtility.importPageAsForm(src, oneBasedPage - 1);
            float scale = Math.min(slotW / srcBox.getWidth(), slotH / srcBox.getHeight());
            float drawnW = srcBox.getWidth() * scale;
            float drawnH = srcBox.getHeight() * scale;
            float drawX = slotX + (slotW - drawnW) / 2f;
            float drawY = slotY + (slotH - drawnH) / 2f;
            cs.saveGraphicsState();
            cs.transform(new Matrix(buildVisualPageTransform(srcPage, drawX, drawY, scale, srcBox)));
            cs.drawForm(form);
            cs.restoreGraphicsState();
        }
        if (border) {
            cs.setLineWidth(0.75f);
            cs.setStrokingColor(Color.GRAY);
            cs.addRect(slotX, slotY, slotW, slotH);
            cs.stroke();
        }
    }

    public static PDRectangle effectiveRotatedBox(PDPage page) {
        PDRectangle box = page.getCropBox() != null ? page.getCropBox() : page.getMediaBox();
        int rot = ((page.getRotation() % 360) + 360) % 360;
        if (rot == 90 || rot == 270) {
            return new PDRectangle(box.getHeight(), box.getWidth());
        }
        return new PDRectangle(box.getWidth(), box.getHeight());
    }

    public static AffineTransform buildVisualPageTransform(
            PDPage page, float targetX, float targetY, float scale, PDRectangle visualBox) {
        // LayerUtility.importPageAsForm already normalizes cropBox rotation and shifts origin.
        // For 90/270-degree pages it scales content into rawBox dimensions, so restore visual aspect ratio here.
        PDRectangle mediaBox = page.getMediaBox();
        PDRectangle cropBox = page.getCropBox() != null ? page.getCropBox() : mediaBox;
        float rawW = Math.max(1f, cropBox.getWidth());
        float rawH = Math.max(1f, cropBox.getHeight());

        AffineTransform at = new AffineTransform();
        at.translate(targetX, targetY);
        at.scale(scale * (visualBox.getWidth() / rawW), scale * (visualBox.getHeight() / rawH));
        at.translate(-(mediaBox.getLowerLeftX() - cropBox.getLowerLeftX()),
                -(mediaBox.getLowerLeftY() - cropBox.getLowerLeftY()));
        return at;
    }

    public static PDRectangle resolveNamedPageSize(String pageSize) {
        if (pageSize == null || pageSize.isBlank()) {
            return PDRectangle.A4;
        }
        return switch (pageSize.trim().toUpperCase(Locale.ROOT)) {
            case "A0" -> PDRectangle.A0;
            case "A1" -> PDRectangle.A1;
            case "A2" -> PDRectangle.A2;
            case "A3" -> PDRectangle.A3;
            case "A4" -> PDRectangle.A4;
            case "A5" -> PDRectangle.A5;
            case "A6" -> PDRectangle.A6;
            case "LETTER" -> PDRectangle.LETTER;
            case "LEGAL" -> PDRectangle.LEGAL;
            case "TABLOID" -> new PDRectangle(792f, 1224f);
            default -> throw PdfException.badRequest("invalid_page_size", "Unsupported pageSize: " + pageSize);
        };
    }

    private static PDRectangle resolveTargetBox(
            PDRectangle currentBox,
            String pageSize,
            String orientation,
            Float customWidth,
            Float customHeight,
            String customUnit) {
        PDRectangle base;
        String sizeKey = (pageSize == null || pageSize.isBlank())
                ? "KEEP"
                : pageSize.trim().toUpperCase(Locale.ROOT);
        if ("KEEP".equals(sizeKey)) {
            base = new PDRectangle(currentBox.getWidth(), currentBox.getHeight());
        } else if ("CUSTOM".equals(sizeKey)) {
            if (customWidth == null || customHeight == null || customWidth <= 0 || customHeight <= 0) {
                throw PdfException.badRequest("invalid_custom_size", "CUSTOM pageSize requires positive width and height.");
            }
            float unitScale = switch ((customUnit == null ? "mm" : customUnit.trim().toLowerCase(Locale.ROOT))) {
                case "mm" -> 72f / 25.4f;
                case "cm" -> 72f / 2.54f;
                case "in" -> 72f;
                default -> throw PdfException.badRequest("invalid_unit", "customUnit must be mm, cm, or in.");
            };
            base = new PDRectangle(customWidth * unitScale, customHeight * unitScale);
        } else {
            base = resolveNamedPageSize(sizeKey);
        }
        if ("PORTRAIT".equalsIgnoreCase(orientation) && base.getWidth() > base.getHeight()) {
            return new PDRectangle(base.getHeight(), base.getWidth());
        }
        if ("LANDSCAPE".equalsIgnoreCase(orientation) && base.getWidth() < base.getHeight()) {
            return new PDRectangle(base.getHeight(), base.getWidth());
        }
        return base;
    }

    private static PDRectangle detectContentBoundingBox(PDFRenderer renderer, PDPage page, int pageIndex)
            throws IOException {
        PDRectangle cropBox = page.getCropBox() != null ? page.getCropBox() : page.getMediaBox();
        BufferedImage img = renderer.renderImageWithDPI(pageIndex, 72f);
        int w = img.getWidth();
        int h = img.getHeight();
        int minX = w;
        int minY = h;
        int maxX = -1;
        int maxY = -1;

        for (int py = 0; py < h; py++) {
            for (int px = 0; px < w; px++) {
                int rgb = img.getRGB(px, py);
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                if (r < 248 || g < 248 || b < 248) {
                    minX = Math.min(minX, px);
                    minY = Math.min(minY, py);
                    maxX = Math.max(maxX, px);
                    maxY = Math.max(maxY, py);
                }
            }
        }
        if (maxX < minX || maxY < minY) {
            return cropBox;
        }
        int rot = ((page.getRotation() % 360) + 360) % 360;
        float cw = cropBox.getWidth();
        float ch = cropBox.getHeight();
        float vw = (rot == 90 || rot == 270) ? ch : cw;
        float vh = (rot == 90 || rot == 270) ? cw : ch;

        double vx1 = (minX / (double) w) * vw;
        double vx2 = ((maxX + 1) / (double) w) * vw;
        double vy1 = vh - ((maxY + 1) / (double) h) * vh;
        double vy2 = vh - (minY / (double) h) * vh;

        double ux1;
        double ux2;
        double uy1;
        double uy2;
        switch (rot) {
            case 90 -> {
                ux1 = cw - vy2;
                ux2 = cw - vy1;
                uy1 = vx1;
                uy2 = vx2;
            }
            case 180 -> {
                ux1 = cw - vx2;
                ux2 = cw - vx1;
                uy1 = ch - vy2;
                uy2 = ch - vy1;
            }
            case 270 -> {
                ux1 = vy1;
                ux2 = vy2;
                uy1 = ch - vx2;
                uy2 = ch - vx1;
            }
            default -> {
                ux1 = vx1;
                ux2 = vx2;
                uy1 = vy1;
                uy2 = vy2;
            }
        }

        float pad = 4f;
        float llx = (float) Math.max(cropBox.getLowerLeftX(), cropBox.getLowerLeftX() + ux1 - pad);
        float urx = (float) Math.min(cropBox.getUpperRightX(), cropBox.getLowerLeftX() + ux2 + pad);
        float lly = (float) Math.max(cropBox.getLowerLeftY(), cropBox.getLowerLeftY() + uy1 - pad);
        float ury = (float) Math.min(cropBox.getUpperRightY(), cropBox.getLowerLeftY() + uy2 + pad);
        return new PDRectangle(llx, lly, Math.max(10f, urx - llx), Math.max(10f, ury - lly));
    }

    private static void stripContentOutsideCrop(PDDocument doc, PDPage page) throws IOException {
        // Rebuild this page from only its visible pixels. Retaining clipped content streams or
        // whole source images would leave data outside the crop recoverable in the saved file.
        PDRectangle visualBox = effectiveRotatedBox(page);
        double area = (double) visualBox.getWidth() * visualBox.getHeight();
        if (!Double.isFinite(area) || area <= 0) {
            throw PdfException.badRequest("invalid_crop_bounds", "Crop dimensions must be finite and positive.");
        }
        float dpi = (float) Math.min(200.0, 72.0 * Math.sqrt(24_000_000.0 / area));
        BufferedImage image = new PDFRenderer(doc).renderImageWithDPI(doc.getPages().indexOf(page), dpi);
        try {
            COSBase parent = page.getCOSObject().getItem(COSName.PARENT);
            page.getCOSObject().clear();
            page.getCOSObject().setItem(COSName.TYPE, COSName.PAGE);
            page.getCOSObject().setItem(COSName.PARENT, parent);
            page.setMediaBox(new PDRectangle(visualBox.getWidth(), visualBox.getHeight()));
            page.setCropBox(page.getMediaBox());
            page.setRotation(0);
            page.setResources(new PDResources());
            PDImageXObject croppedImage = LosslessFactory.createFromImage(doc, image);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.drawImage(croppedImage, 0, 0, visualBox.getWidth(), visualBox.getHeight());
            }
        } finally {
            image.flush();
        }
    }

    private static void sortInputs(List<LoadedInput> inputs, String sortType) {
        if (sortType == null || sortType.isBlank() || "orderProvided".equalsIgnoreCase(sortType)) {
            return;
        }
        switch (sortType) {
            case "byFileName" -> inputs.sort(Comparator.comparing(
                    i -> i.filename() == null ? "" : i.filename().toLowerCase(Locale.ROOT)));
            case "byDateModified" -> inputs.sort(Comparator.comparing(
                    i -> safeDate(i.document().getDocumentInformation(), true)));
            case "byDateCreated" -> inputs.sort(Comparator.comparing(
                    i -> safeDate(i.document().getDocumentInformation(), false)));
            case "byPDFTitle" -> inputs.sort(Comparator.comparing(i -> {
                String title = i.document().getDocumentInformation().getTitle();
                return title == null ? "" : title.toLowerCase(Locale.ROOT);
            }));
            default -> throw PdfException.badRequest("invalid_sort_type", "Unsupported sortType: " + sortType);
        }
    }

    private static long safeDate(PDDocumentInformation info, boolean modified) {
        if (info == null) {
            return 0L;
        }
        Calendar cal = modified ? info.getModificationDate() : info.getCreationDate();
        return cal == null ? 0L : cal.getTimeInMillis();
    }

    private static void stripSignatureFields(PDDocument doc) throws IOException {
        PDAcroForm acroForm = doc.getDocumentCatalog().getAcroForm();
        if (acroForm == null) {
            return;
        }
        List<PDField> kept = new ArrayList<>();
        for (PDField field : acroForm.getFields()) {
            if (!(field instanceof PDSignatureField)) {
                kept.add(field);
            }
        }
        acroForm.setFields(kept);
    }

    private static float nonNegative(Float value, float defaultValue) {
        if (value == null) {
            return defaultValue;
        }
        return Math.max(0f, value);
    }

    private static void closeQuietly(PDDocument doc) {
        if (doc != null) {
            try {
                doc.close();
            } catch (IOException ignored) {
                // Best-effort cleanup.
            }
        }
    }

    private record LoadedInput(int index, String filename, PDDocument document) {}

    private record TocEntry(String title, int pageIndex) {}
}
