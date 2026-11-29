package com.hoamzdev.pdf_tools.pdf.service;

import java.awt.Color;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import com.hoamzdev.pdf_tools.common.exception.PdfException;
import com.hoamzdev.pdf_tools.pdf.support.PageSelectionParser;
import com.hoamzdev.pdf_tools.pdf.support.PdfDocumentLoader;
import com.hoamzdev.pdf_tools.pdf.support.UploadValidator;
import com.hoamzdev.pdf_tools.pdf.support.ZipOutputService;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PdfPageAndSplitServiceTests {
    private static final Path PROJECT_PDF = Path.of("DINH_HUONG_KIEN_TRUC_PROJECT.pdf");

    private final UploadValidator validator = new UploadValidator();
    private final PdfDocumentLoader loader = new PdfDocumentLoader(validator);
    private final PageSelectionParser pageParser = new PageSelectionParser();
    private final ZipOutputService zipService = new ZipOutputService();
    private final PdfPageService pageService = new PdfPageService(loader, validator, pageParser);
    private final PdfSplitService splitService = new PdfSplitService(loader, pageParser, zipService);

    @Test
    void mergeRearrangeRemoveRotateAndSinglePageUseProjectPdf() throws IOException {
        byte[] projectBytes = Files.readAllBytes(PROJECT_PDF);
        int basePages;
        try (PDDocument doc = Loader.loadPDF(projectBytes)) {
            basePages = doc.getNumberOfPages();
        }
        assertThat(basePages).isGreaterThanOrEqualTo(2);

        var file1 = new MockMultipartFile("fileInput", "first.pdf", "application/pdf", projectBytes);
        var file2 = new MockMultipartFile("fileInput", "second.pdf", "application/pdf", projectBytes);

        byte[] merged = pageService.mergePdfs(List.of(file1, file2), "orderProvided", false, true);
        try (PDDocument doc = Loader.loadPDF(merged)) {
            assertThat(doc.getNumberOfPages()).isEqualTo(basePages * 2);
            assertThat(doc.getDocumentCatalog().getDocumentOutline()).isNotNull();
        }

        byte[] rearranged = pageService.rearrangePages(file1, "CUSTOM", "2,1,2");
        try (PDDocument doc = Loader.loadPDF(rearranged)) {
            assertThat(doc.getNumberOfPages()).isEqualTo(3);
        }

        byte[] removed = pageService.removePages(file1, "1");
        try (PDDocument doc = Loader.loadPDF(removed)) {
            assertThat(doc.getNumberOfPages()).isEqualTo(basePages - 1);
        }

        byte[] rotated = pageService.rotatePages(file1, 90, "1");
        try (PDDocument doc = Loader.loadPDF(rotated)) {
            assertThat(doc.getPage(0).getRotation()).isEqualTo(90);
        }

        byte[] single = pageService.combineIntoSinglePage(file1);
        try (PDDocument doc = Loader.loadPDF(single)) {
            assertThat(doc.getNumberOfPages()).isEqualTo(1);
            assertThat(doc.getPage(0).getMediaBox().getHeight()).isGreaterThan(1000f);
        }
    }

    @Test
    void cropWithRemoveDataOutsideCropStripsOutOfBoundsTextAndAutoCropHandlesRotation() throws IOException {
        byte[] synthetic;
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(new PDRectangle(600, 800));
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(50, 700);
                cs.showText("TOP_KEEP_TEXT");
                cs.endText();

                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(50, 60);
                cs.showText("BOTTOM_SECRET_REMOVED");
                cs.endText();
            }
            synthetic = saveDoc(doc);
        }

        var upload = new MockMultipartFile("fileInput", "crop.pdf", "application/pdf", synthetic);
        byte[] cropped = pageService.cropPages(upload, false, "1", 0f, 500f, 600f, 300f, true);
        try (PDDocument doc = Loader.loadPDF(cropped)) {
            String extracted = new PDFTextStripper().getText(doc);
            assertThat(extracted).doesNotContain("BOTTOM_SECRET_REMOVED");
            assertThat(doc.getPage(0).getMediaBox().getHeight()).isEqualTo(300f);
            assertThat(doc.getPage(0).getResources().getXObjectNames()).isNotEmpty();
        }

        // Rotated 90-degree page with dark box on visual left should auto-crop without clipping content.
        byte[] rotatedPdf;
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(new PDRectangle(600, 800));
            page.setRotation(90);
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.setNonStrokingColor(Color.BLACK);
                cs.addRect(100, 300, 150, 200);
                cs.fill();
            }
            rotatedPdf = saveDoc(doc);
        }
        var rotUpload = new MockMultipartFile("fileInput", "rot.pdf", "application/pdf", rotatedPdf);
        byte[] autoCropped = pageService.cropPages(rotUpload, true, "1", null, null, null, null, false);
        try (PDDocument doc = Loader.loadPDF(autoCropped)) {
            PDRectangle cropBox = doc.getPage(0).getCropBox();
            assertThat(cropBox.getLowerLeftX()).isLessThanOrEqualTo(105f);
            assertThat(cropBox.getUpperRightX()).isGreaterThanOrEqualTo(245f);
            assertThat(cropBox.getLowerLeftY()).isLessThanOrEqualTo(305f);
            assertThat(cropBox.getUpperRightY()).isGreaterThanOrEqualTo(495f);
        }
    }

    @Test
    void layoutRejectsOverflowGridAndHandlesRotatedPagesWithoutDoubleRotation() throws IOException {
        byte[] projectBytes = Files.readAllBytes(PROJECT_PDF);
        var upload = new MockMultipartFile("fileInput", "arch.pdf", "application/pdf", projectBytes);

        assertThatThrownBy(() -> pageService.createPageLayout(
                upload, "CUSTOM", null, 65536, 65536, "LANDSCAPE",
                "BY_ROWS", "LTR", 4f, 4f, 4f, 4f, 4f, false, 1f))
                .isInstanceOf(PdfException.class)
                .satisfies(ex -> assertThat(((PdfException) ex).getCode()).isEqualTo("invalid_layout_grid"));

        byte[] rotated = pageService.rotatePages(upload, 90, "all");
        var rotUpload = new MockMultipartFile("fileInput", "rot.pdf", "application/pdf", rotated);
        byte[] layout = pageService.createPageLayout(
                rotUpload, "DEFAULT", 2, null, null, "LANDSCAPE",
                "BY_ROWS", "LTR", 8f, 12f, 12f, 12f, 12f, true, 1f);
        try (PDDocument doc = Loader.loadPDF(layout)) {
            assertThat(doc.getNumberOfPages()).isGreaterThanOrEqualTo(1);
        }

        byte[] scaled = pageService.scalePages(rotUpload, 1.0f, "A4", "LANDSCAPE", null, null, null);
        try (PDDocument doc = Loader.loadPDF(scaled)) {
            assertThat(doc.getPage(0).getMediaBox().getWidth())
                    .isGreaterThan(doc.getPage(0).getMediaBox().getHeight());
        }

        byte[] booklet = pageService.imposeBooklet(upload, 2, true, "LEFT", true, 10f, true, "BOTH", false);
        try (PDDocument doc = Loader.loadPDF(booklet)) {
            assertThat(doc.getNumberOfPages()).isGreaterThanOrEqualTo(2);
        }
    }

    @Test
    void splitEndpointsAndAutoSplitAvoidFalsePositivesOnRegularPages() throws IOException {
        byte[] projectBytes = Files.readAllBytes(PROJECT_PDF);
        int total;
        try (PDDocument doc = Loader.loadPDF(projectBytes)) {
            total = doc.getNumberOfPages();
        }
        var upload = new MockMultipartFile("fileInput", "arch.pdf", "application/pdf", projectBytes);

        byte[] boundaryZip = splitService.splitByPageBoundaries(upload, "1");
        Map<String, byte[]> boundaryEntries = unzip(boundaryZip);
        assertThat(boundaryEntries).hasSize(2);
        try (PDDocument firstPart = Loader.loadPDF(boundaryEntries.values().iterator().next())) {
            assertThat(firstPart.getNumberOfPages()).isEqualTo(1);
        }

        byte[] countZip = splitService.splitBySizeOrCount(upload, 2, "2");
        assertThat(unzip(countZip)).hasSize(Math.min(2, total));

        byte[] sectionZip = splitService.splitBySections(upload, 2, 1, false, "CUSTOM", "1");
        assertThat(unzip(sectionZip)).hasSize(total + 1);

        byte[] posterZip = splitService.splitForPosterPrint(upload, "A4", 2, 1, false);
        assertThat(unzip(posterZip)).hasSize(total);
    }

    private static byte[] saveDoc(PDDocument doc) throws IOException {
        var baos = new ByteArrayOutputStream();
        doc.save(baos);
        return baos.toByteArray();
    }

    private static Map<String, byte[]> unzip(byte[] zipBytes) throws IOException {
        Map<String, byte[]> map = new LinkedHashMap<>();
        try (var zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                map.put(entry.getName(), zis.readAllBytes());
            }
        }
        return map;
    }
}
