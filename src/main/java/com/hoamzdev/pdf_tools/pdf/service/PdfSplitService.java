package com.hoamzdev.pdf_tools.pdf.service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import com.hoamzdev.pdf_tools.common.exception.PdfException;
import com.hoamzdev.pdf_tools.pdf.support.PageSelectionParser;
import com.hoamzdev.pdf_tools.pdf.support.PdfDocumentLoader;
import com.hoamzdev.pdf_tools.pdf.support.PdfResponseFactory;
import com.hoamzdev.pdf_tools.pdf.support.ZipOutputService;
import com.hoamzdev.pdf_tools.pdf.support.ZipOutputService.ZipEntryData;
import org.apache.pdfbox.multipdf.LayerUtility;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.apache.pdfbox.util.Matrix;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class PdfSplitService {
    private final PdfDocumentLoader loader;
    private final PageSelectionParser pageParser;
    private final ZipOutputService zipService;

    public PdfSplitService(PdfDocumentLoader loader, PageSelectionParser pageParser, ZipOutputService zipService) {
        this.loader = loader;
        this.pageParser = pageParser;
        this.zipService = zipService;
    }

    /**
     * Splits at explicit boundary page numbers (each listed page ends a segment).
     * When pageNumbers is blank or "all", splits into 1-page PDFs.
     */
    public byte[] splitByPageBoundaries(MultipartFile file, String pageNumbers) {
        String base = PdfResponseFactory.baseName(file.getOriginalFilename(), "document");
        try (PDDocument src = loader.open(file)) {
            int total = src.getNumberOfPages();
            if (total == 0) {
                throw PdfException.badRequest("empty_pdf", "Document has no pages.");
            }
            TreeSet<Integer> boundaries = new TreeSet<>();
            if (pageNumbers == null || pageNumbers.isBlank() || "all".equalsIgnoreCase(pageNumbers.trim())) {
                for (int p = 1; p < total; p++) {
                    boundaries.add(p);
                }
            } else {
                for (Integer p : pageParser.parseSelection(pageNumbers, total)) {
                    if (p < total) {
                        boundaries.add(p);
                    }
                }
            }

            List<ZipEntryData> entries = new ArrayList<>();
            int start = 1;
            int part = 1;
            for (int end : boundaries) {
                if (end >= start) {
                    entries.add(new ZipEntryData(
                            base + "_part_" + part++ + ".pdf",
                            extractRange(src, start, end, false)));
                    start = end + 1;
                }
            }
            if (start <= total) {
                entries.add(new ZipEntryData(
                        base + "_part_" + part + ".pdf",
                        extractRange(src, start, total, false)));
            }
            return zipService.zipPdfs(entries);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("split_failed", "Failed to split PDF.", ex);
        }
    }

    public byte[] splitBySections(
            MultipartFile file,
            Integer horizontalDivisions,
            Integer verticalDivisions,
            Boolean merge,
            String splitMode,
            String pageNumbers) {
        int hDiv = horizontalDivisions == null ? 1 : horizontalDivisions;
        int vDiv = verticalDivisions == null ? 2 : verticalDivisions;
        if (hDiv < 1 || vDiv < 1 || hDiv > 20 || vDiv > 20) {
            throw PdfException.badRequest("invalid_divisions", "Divisions must be between 1 and 20.");
        }
        String base = PdfResponseFactory.baseName(file.getOriginalFilename(), "document");
        boolean mergeResult = Boolean.TRUE.equals(merge);

        try (PDDocument src = loader.open(file)) {
            int total = src.getNumberOfPages();
            Set<Integer> pagesToSplit = resolveSectionSplitPages(splitMode, pageNumbers, total);
            List<ZipEntryData> entries = new ArrayList<>();
            PDDocument mergedDoc = mergeResult ? new PDDocument() : null;

            try {
                for (int p = 1; p <= total; p++) {
                    PDPage srcPage = src.getPage(p - 1);
                    if (!pagesToSplit.contains(p)) {
                        if (mergeResult) {
                            mergedDoc.importPage(srcPage);
                        } else {
                            entries.add(new ZipEntryData(
                                    base + "_page_" + p + ".pdf",
                                    extractRange(src, p, p, false)));
                        }
                        continue;
                    }
                    PDRectangle box = srcPage.getCropBox() != null ? srcPage.getCropBox() : srcPage.getMediaBox();
                    float tileW = box.getWidth() / hDiv;
                    float tileH = box.getHeight() / vDiv;

                    int tileIndex = 1;
                    for (int row = vDiv - 1; row >= 0; row--) {
                        for (int col = 0; col < hDiv; col++) {
                            float llx = box.getLowerLeftX() + col * tileW;
                            float lly = box.getLowerLeftY() + row * tileH;
                            PDRectangle tileBox = new PDRectangle(llx, lly, tileW, tileH);
                            if (mergeResult) {
                                PDPage imported = mergedDoc.importPage(srcPage);
                                imported.setCropBox(tileBox);
                                imported.setMediaBox(tileBox);
                            } else {
                                try (PDDocument tileDoc = new PDDocument()) {
                                    PDPage imported = tileDoc.importPage(srcPage);
                                    imported.setCropBox(tileBox);
                                    imported.setMediaBox(tileBox);
                                    entries.add(new ZipEntryData(
                                            base + "_page_" + p + "_section_" + tileIndex++ + ".pdf",
                                            loader.saveToBytes(tileDoc)));
                                }
                            }
                        }
                    }
                }
                if (mergeResult) {
                    entries.add(new ZipEntryData(base + "_sections.pdf", loader.saveToBytes(mergedDoc)));
                }
            } finally {
                if (mergedDoc != null) {
                    mergedDoc.close();
                }
            }
            return zipService.zipPdfs(entries);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("split_sections_failed", "Failed to split PDF by sections.", ex);
        }
    }

    public byte[] splitBySizeOrCount(MultipartFile file, Integer splitType, String splitValue) {
        if (splitType == null || splitValue == null || splitValue.isBlank()) {
            throw PdfException.badRequest("invalid_split_params", "splitType and splitValue are required.");
        }
        String base = PdfResponseFactory.baseName(file.getOriginalFilename(), "document");
        try (PDDocument src = loader.open(file)) {
            int total = src.getNumberOfPages();
            if (total == 0) {
                throw PdfException.badRequest("empty_pdf", "Document has no pages.");
            }
            List<ZipEntryData> entries = switch (splitType) {
                case 0 -> splitByMaxFileSize(src, base, parseByteSize(splitValue));
                case 1 -> splitByPagesPerFile(src, base, parsePositiveCount(splitValue));
                case 2 -> splitByTargetDocumentCount(src, base, parsePositiveCount(splitValue));
                default -> throw PdfException.badRequest("invalid_split_type", "splitType must be 0, 1, or 2.");
            };
            return zipService.zipPdfs(entries);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("split_size_count_failed", "Failed to split PDF.", ex);
        }
    }

    public byte[] splitByBookmarks(
            MultipartFile file,
            Integer bookmarkLevel,
            Boolean includeMetadata,
            Boolean allowDuplicates) {
        int targetLevel = (bookmarkLevel == null || bookmarkLevel < 1) ? 1 : bookmarkLevel;
        boolean copyMeta = Boolean.TRUE.equals(includeMetadata);
        boolean allowDup = Boolean.TRUE.equals(allowDuplicates);
        String base = PdfResponseFactory.baseName(file.getOriginalFilename(), "document");

        try (PDDocument src = loader.open(file)) {
            int total = src.getNumberOfPages();
            PDDocumentOutline outline = src.getDocumentCatalog().getDocumentOutline();
            if (outline == null) {
                throw PdfException.badRequest("no_bookmarks", "This PDF does not contain bookmarks/chapters.");
            }
            List<ChapterMarker> markers = new ArrayList<>();
            collectBookmarkMarkers(src, outline.getFirstChild(), 1, targetLevel, markers);
            if (markers.isEmpty()) {
                throw PdfException.badRequest("no_matching_bookmarks",
                        "No bookmarks found at level " + targetLevel + ".");
            }

            List<ZipEntryData> entries = new ArrayList<>();
            Set<Integer> seenStartPages = new HashSet<>();
            List<ChapterMarker> filtered = new ArrayList<>();
            for (ChapterMarker marker : markers) {
                if (allowDup || seenStartPages.add(marker.startPage())) {
                    filtered.add(marker);
                }
            }
            filtered.sort((a, b) -> Integer.compare(a.startPage(), b.startPage()));

            for (int i = 0; i < filtered.size(); i++) {
                ChapterMarker current = filtered.get(i);
                int start = current.startPage();
                int end = (i + 1 < filtered.size())
                        ? Math.max(start, filtered.get(i + 1).startPage() - 1)
                        : total;
                String title = current.title().isBlank() ? "chapter_" + (i + 1) : current.title();
                entries.add(new ZipEntryData(
                        base + "_" + title + ".pdf",
                        extractRange(src, start, end, copyMeta)));
            }
            return zipService.zipPdfs(entries);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("split_chapters_failed", "Failed to split PDF by chapters.", ex);
        }
    }

    public byte[] splitForPosterPrint(
            MultipartFile file,
            String pageSize,
            Integer xFactor,
            Integer yFactor,
            Boolean rightToLeft) {
        int cols = xFactor == null ? 2 : xFactor;
        int rows = yFactor == null ? 2 : yFactor;
        if (cols < 1 || rows < 1 || cols > 20 || rows > 20) {
            throw PdfException.badRequest("invalid_poster_factors", "xFactor and yFactor must be between 1 and 20.");
        }
        PDRectangle posterPageSize = PdfPageService.resolveNamedPageSize(pageSize);
        boolean rtl = Boolean.TRUE.equals(rightToLeft);
        String base = PdfResponseFactory.baseName(file.getOriginalFilename(), "document");

        try (PDDocument src = loader.open(file)) {
            int total = src.getNumberOfPages();
            List<ZipEntryData> entries = new ArrayList<>();

            for (int pageIdx = 0; pageIdx < total; pageIdx++) {
                try (PDDocument posterDoc = new PDDocument()) {
                    LayerUtility layerUtility = new LayerUtility(posterDoc);
                    PDPage srcPage = src.getPage(pageIdx);
                    PDRectangle srcBox = PdfPageService.effectiveRotatedBox(srcPage);
                    PDFormXObject form = layerUtility.importPageAsForm(src, pageIdx);

                    float totalPosterW = posterPageSize.getWidth() * cols;
                    float totalPosterH = posterPageSize.getHeight() * rows;
                    float scale = Math.min(totalPosterW / srcBox.getWidth(), totalPosterH / srcBox.getHeight());

                    for (int r = rows - 1; r >= 0; r--) {
                        for (int c = 0; c < cols; c++) {
                            int col = rtl ? (cols - 1 - c) : c;
                            PDPage tilePage = new PDPage(posterPageSize);
                            posterDoc.addPage(tilePage);

                            float originX = -col * posterPageSize.getWidth();
                            float originY = -r * posterPageSize.getHeight();
                            try (PDPageContentStream cs = new PDPageContentStream(posterDoc, tilePage)) {
                                cs.saveGraphicsState();
                                cs.transform(new Matrix(PdfPageService.buildVisualPageTransform(
                                        srcPage, originX, originY, scale, srcBox)));
                                cs.drawForm(form);
                                cs.restoreGraphicsState();
                            }
                        }
                    }
                    entries.add(new ZipEntryData(
                            base + "_poster_page_" + (pageIdx + 1) + ".pdf",
                            loader.saveToBytes(posterDoc)));
                }
            }
            return zipService.zipPdfs(entries);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("poster_split_failed", "Failed to split PDF for poster print.", ex);
        }
    }

    private List<ZipEntryData> splitByMaxFileSize(PDDocument src, String base, long maxBytes) throws IOException {
        List<ZipEntryData> entries = new ArrayList<>();
        int total = src.getNumberOfPages();
        int start = 1;
        int part = 1;
        while (start <= total) {
            int end = start;
            byte[] lastValid = extractRange(src, start, end, false);
            while (end < total) {
                byte[] candidate = extractRange(src, start, end + 1, false);
                if (candidate.length > maxBytes) {
                    break;
                }
                lastValid = candidate;
                end++;
            }
            entries.add(new ZipEntryData(base + "_part_" + part++ + ".pdf", lastValid));
            start = end + 1;
        }
        return entries;
    }

    private List<ZipEntryData> splitByPagesPerFile(PDDocument src, String base, int pagesPerFile) throws IOException {
        List<ZipEntryData> entries = new ArrayList<>();
        int total = src.getNumberOfPages();
        int part = 1;
        for (int start = 1; start <= total; start += pagesPerFile) {
            int end = Math.min(total, start + pagesPerFile - 1);
            entries.add(new ZipEntryData(base + "_part_" + part++ + ".pdf", extractRange(src, start, end, false)));
        }
        return entries;
    }

    private List<ZipEntryData> splitByTargetDocumentCount(PDDocument src, String base, int docCount) throws IOException {
        int total = src.getNumberOfPages();
        int actualDocs = Math.min(docCount, total);
        int baseSize = total / actualDocs;
        int remainder = total % actualDocs;
        List<ZipEntryData> entries = new ArrayList<>(actualDocs);
        int start = 1;
        for (int i = 0; i < actualDocs; i++) {
            int size = baseSize + (i < remainder ? 1 : 0);
            int end = start + size - 1;
            entries.add(new ZipEntryData(base + "_part_" + (i + 1) + ".pdf", extractRange(src, start, end, false)));
            start = end + 1;
        }
        return entries;
    }

    private byte[] extractRange(PDDocument src, int startOneBased, int endOneBased, boolean includeMetadata)
            throws IOException {
        try (PDDocument out = new PDDocument()) {
            for (int p = startOneBased; p <= endOneBased; p++) {
                out.importPage(src.getPage(p - 1));
            }
            if (includeMetadata && src.getDocumentInformation() != null) {
                PDDocumentInformation info = src.getDocumentInformation();
                PDDocumentInformation copy = new PDDocumentInformation();
                copy.setTitle(info.getTitle());
                copy.setAuthor(info.getAuthor());
                copy.setSubject(info.getSubject());
                copy.setKeywords(info.getKeywords());
                copy.setCreator(info.getCreator());
                out.setDocumentInformation(copy);
            }
            return loader.saveToBytes(out);
        }
    }

    private byte[] extractIndices(PDDocument src, List<Integer> zeroBasedIndices) throws IOException {
        try (PDDocument out = new PDDocument()) {
            for (int idx : zeroBasedIndices) {
                out.importPage(src.getPage(idx));
            }
            return loader.saveToBytes(out);
        }
    }

    private Set<Integer> resolveSectionSplitPages(String splitMode, String pageNumbers, int total) {
        String mode = (splitMode == null || splitMode.isBlank())
                ? "SPLIT_ALL"
                : splitMode.trim().toUpperCase(Locale.ROOT);
        Set<Integer> result = new HashSet<>();
        switch (mode) {
            case "CUSTOM" -> result.addAll(pageParser.parseSelection(pageNumbers, total));
            case "SPLIT_ALL" -> {
                for (int p = 1; p <= total; p++) {
                    result.add(p);
                }
            }
            case "SPLIT_ALL_EXCEPT_FIRST" -> {
                for (int p = 2; p <= total; p++) {
                    result.add(p);
                }
            }
            case "SPLIT_ALL_EXCEPT_LAST" -> {
                for (int p = 1; p < total; p++) {
                    result.add(p);
                }
            }
            case "SPLIT_ALL_EXCEPT_FIRST_AND_LAST" -> {
                for (int p = 2; p < total; p++) {
                    result.add(p);
                }
            }
            default -> throw PdfException.badRequest("invalid_split_mode", "Unsupported splitMode: " + splitMode);
        }
        return result;
    }

    private static void collectBookmarkMarkers(
            PDDocument doc,
            PDOutlineItem item,
            int currentLevel,
            int targetLevel,
            List<ChapterMarker> out) throws IOException {
        while (item != null) {
            if (currentLevel == targetLevel) {
                int pageIndex = resolveDestinationPageIndex(doc, item);
                if (pageIndex >= 0) {
                    out.add(new ChapterMarker(item.getTitle() == null ? "" : item.getTitle(), pageIndex + 1));
                }
            } else if (currentLevel < targetLevel && item.hasChildren()) {
                collectBookmarkMarkers(doc, item.getFirstChild(), currentLevel + 1, targetLevel, out);
            }
            item = item.getNextSibling();
        }
    }

    private static int resolveDestinationPageIndex(PDDocument doc, PDOutlineItem item) throws IOException {
        if (item.getDestination() instanceof PDPageDestination pageDest) {
            int idx = pageDest.retrievePageNumber();
            if (idx >= 0) {
                return idx;
            }
            if (pageDest.getPage() != null) {
                return doc.getPages().indexOf(pageDest.getPage());
            }
        }
        return -1;
    }

    private static long parseByteSize(String spec) {
        String clean = spec.trim().toUpperCase(Locale.ROOT).replaceAll("\\s+", "");
        long multiplier = 1L;
        String numPart = clean;
        if (clean.endsWith("GB")) {
            multiplier = 1024L * 1024L * 1024L;
            numPart = clean.substring(0, clean.length() - 2);
        } else if (clean.endsWith("MB")) {
            multiplier = 1024L * 1024L;
            numPart = clean.substring(0, clean.length() - 2);
        } else if (clean.endsWith("KB")) {
            multiplier = 1024L;
            numPart = clean.substring(0, clean.length() - 2);
        } else if (clean.endsWith("B")) {
            numPart = clean.substring(0, clean.length() - 1);
        }
        try {
            double val = Double.parseDouble(numPart);
            long bytes = Math.round(val * multiplier);
            if (bytes <= 0) {
                throw new NumberFormatException();
            }
            return bytes;
        } catch (NumberFormatException ex) {
            throw PdfException.badRequest("invalid_size", "Invalid split size specification: " + spec);
        }
    }

    private static int parsePositiveCount(String value) {
        try {
            int parsed = Integer.parseInt(value.trim());
            if (parsed <= 0) {
                throw new NumberFormatException();
            }
            return parsed;
        } catch (NumberFormatException ex) {
            throw PdfException.badRequest("invalid_count", "splitValue must be a positive integer.");
        }
    }

    private record ChapterMarker(String title, int startPage) {}
}
