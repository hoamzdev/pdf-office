package com.hoamzdev.pdf_tools.pdf.service;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.imageio.ImageIO;

import com.hoamzdev.pdf_tools.common.exception.PdfException;
import com.hoamzdev.pdf_tools.config.properties.PdfProperties;
import com.hoamzdev.pdf_tools.pdf.dto.PdfDtos.AutoRotateReport;
import com.hoamzdev.pdf_tools.pdf.support.PageSelectionParser;
import com.hoamzdev.pdf_tools.pdf.support.PdfDocumentLoader;
import com.hoamzdev.pdf_tools.pdf.support.TempWorkspaceService;
import com.hoamzdev.pdf_tools.pdf.support.UploadValidator;
import com.hoamzdev.pdf_tools.pdf.support.ZipOutputService;
import com.hoamzdev.pdf_tools.system.service.FontService;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PdfSecurityAndContentServiceTests {
    private static final Path PROJECT_PDF = Path.of("DINH_HUONG_KIEN_TRUC_PROJECT.pdf");

    @TempDir
    Path tempDir;

    @Test
    void restoreProtectionPreservesOwnerRestrictionsAndRejectsUnrecoverableSeparateUserPassword()
            throws IOException {
        var validator = new UploadValidator();
        var loader = new PdfDocumentLoader(validator);
        var fontService = new FontService(new PdfProperties(tempDir, List.of()));
        var securityService = new PdfSecurityService(loader, validator, fontService);

        byte[] projectBytes = Files.readAllBytes(PROJECT_PDF);
        var rawFile = new MockMultipartFile("fileInput", "arch.pdf", "application/pdf", projectBytes);

        // Case 1: No opening password + owner password with preventPrinting & preventModify.
        byte[] ownerProtected = securityService.addPassword(
                rawFile, "", "ownerSecret", 128, null, false,
                false, false, false, false, true, false, true, false);
        var protectedUpload = new MockMultipartFile("fileInput", "protected.pdf", "application/pdf", ownerProtected);

        byte[] sessionUnlocked = securityService.prepareSession(protectedUpload, "ownerSecret", "rotate-pdf");
        var unlockedUpload = new MockMultipartFile("fileInput", "edited.pdf", "application/pdf", sessionUnlocked);
        var sourceUpload = new MockMultipartFile("sourceFile", "source.pdf", "application/pdf", ownerProtected);

        byte[] restored = securityService.restoreProtection(unlockedUpload, sourceUpload, "ownerSecret");
        try (PDDocument userView = Loader.loadPDF(restored)) {
            assertThat(userView.isEncrypted()).isTrue();
            assertThat(userView.getCurrentAccessPermission().canPrint()).isFalse();
            assertThat(userView.getCurrentAccessPermission().canModify()).isFalse();
        }

        // Case 2: Separate opening password ("userOpen") != owner password ("ownerSecret").
        byte[] dualProtected = securityService.addPassword(
                rawFile, "userOpen", "ownerSecret", 256, null, false,
                false, false, false, false, true, false, true, false);
        var dualSource = new MockMultipartFile("sourceFile", "dual.pdf", "application/pdf", dualProtected);
        assertThatThrownBy(() -> securityService.restoreProtection(unlockedUpload, dualSource, "ownerSecret"))
                .isInstanceOf(PdfException.class)
                .satisfies(ex -> assertThat(((PdfException) ex).getStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY));
    }

    @Test
    void addRemovePasswordAndWatermarkWorkOnProjectPdf() throws IOException {
        var validator = new UploadValidator();
        var loader = new PdfDocumentLoader(validator);
        var fontService = new FontService(new PdfProperties(tempDir, List.of()));
        var securityService = new PdfSecurityService(loader, validator, fontService);

        byte[] projectBytes = Files.readAllBytes(PROJECT_PDF);
        var upload = new MockMultipartFile("fileInput", "arch.pdf", "application/pdf", projectBytes);

        byte[] encrypted = securityService.addPassword(
                upload, "open123", "owner123", 256, null, false,
                true, true, true, true, true, true, true, true);
        var encUpload = new MockMultipartFile("fileInput", "enc.pdf", "application/pdf", encrypted);

        assertThatThrownBy(() -> securityService.prepareSession(encUpload, "wrong", "merge-pdfs"))
                .isInstanceOf(PdfException.class)
                .satisfies(ex -> assertThat(((PdfException) ex).getCode()).isEqualTo("pdf_invalid_password"));

        byte[] retained = securityService.removePassword(encUpload, null, "owner123", null, "keptPwd", false);
        try (PDDocument reopened = Loader.loadPDF(retained, "keptPwd")) {
            assertThat(reopened.getCurrentAccessPermission().canModify()).isTrue();
        }

        byte[] fullyUnlocked = securityService.removePassword(
                new MockMultipartFile("fileInput", "kept.pdf", "application/pdf", retained),
                "keptPwd", null, null, null, true);
        try (PDDocument open = Loader.loadPDF(fullyUnlocked)) {
            assertThat(open.isEncrypted()).isFalse();
        }

        byte[] watermarked = securityService.addWatermark(
                upload, "text", "CONFIDENTIAL", null, 28f, 45f, 0.35f,
                60, 60, "", "", false);
        try (PDDocument doc = Loader.loadPDF(watermarked)) {
            assertThat(doc.getNumberOfPages()).isGreaterThan(0);
        }

        assertThat(PdfSecurityService.isReadOnlyEndpoint("/api/v1/convert/pdf/text")).isTrue();
        assertThat(PdfSecurityService.isReadOnlyEndpoint("pdf-to-img")).isTrue();
        assertThat(PdfSecurityService.isReadOnlyEndpoint("list-attachments")).isTrue();
        assertThat(PdfSecurityService.isReadOnlyEndpoint("view-pdf")).isTrue();
        assertThat(PdfSecurityService.isReadOnlyEndpoint("rotate-pdf")).isFalse();
        assertThat(PdfSecurityService.isReadOnlyEndpoint("rotate-pdf/pdf/img")).isFalse();
        assertThat(PdfSecurityService.isReadOnlyEndpoint("/api/v1/misc/auto-rotate-pdf?dryRun=false")).isFalse();
        assertThat(PdfSecurityService.isReadOnlyEndpoint(null)).isFalse();
    }

    @Test
    void contentToolsPageNumbersBlanksImagesCompressAndAutoRotateWork() throws IOException {
        var validator = new UploadValidator();
        var loader = new PdfDocumentLoader(validator);
        var pageParser = new PageSelectionParser();
        var zipService = new ZipOutputService();
        var workspaceService = new TempWorkspaceService(new PdfProperties(tempDir, List.of()));
        var contentService = new PdfContentService(loader, pageParser, zipService, workspaceService);

        byte[] projectBytes = Files.readAllBytes(PROJECT_PDF);
        var projectUpload = new MockMultipartFile("fileInput", "arch.pdf", "application/pdf", projectBytes);

        byte[] numbered = contentService.addPageNumbers(
                projectUpload, "medium", 8, 11f, "helvetica", "#333333",
                1, "all", null, "{n}/{total}", 0);
        assertThat(numbered.length).isGreaterThan(1000);

        byte[] compressed = contentService.compressPdf(
                projectUpload, 6, false, false, null, null, false, false, null);
        try (PDDocument doc = Loader.loadPDF(compressed)) {
            assertThat(doc.getNumberOfPages()).isGreaterThan(0);
        }

        Object reportObj = contentService.analyzePageOrientation(projectUpload, "auto", 50.0, true, true);
        assertThat(reportObj).isInstanceOf(AutoRotateReport.class);
        AutoRotateReport report = (AutoRotateReport) reportObj;
        assertThat(report.totalPages()).isGreaterThan(0);
        assertThat(report.pages()).hasSize(report.totalPages());

        assertThatThrownBy(() -> contentService.analyzePageOrientation(projectUpload, "osd", 50.0, true, true))
                .isInstanceOf(PdfException.class)
                .satisfies(ex -> assertThat(((PdfException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

        // Synthetic PDF with one image page and one blank page.
        byte[] twoPagesWithImageAndBlank;
        try (PDDocument doc = new PDDocument()) {
            PDPage p1 = new PDPage(PDRectangle.A4);
            doc.addPage(p1);
            BufferedImage img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < 32; y++) {
                for (int x = 0; x < 32; x++) {
                    img.setRGB(x, y, Color.DARK_GRAY.getRGB());
                }
            }
            var pdImg = LosslessFactory.createFromImage(doc, img);
            try (PDPageContentStream cs = new PDPageContentStream(doc, p1)) {
                cs.drawImage(pdImg, 100, 500, 100, 100);
            }
            doc.addPage(new PDPage(PDRectangle.A4));
            var out = new ByteArrayOutputStream();
            doc.save(out);
            twoPagesWithImageAndBlank = out.toByteArray();
        }
        var twoPageUpload = new MockMultipartFile("fileInput", "two.pdf", "application/pdf", twoPagesWithImageAndBlank);

        List<String> blankZipEntries = unzipNames(contentService.removeBlankPages(twoPageUpload, 10, 99.9f));
        assertThat(blankZipEntries).anyMatch(name -> name.contains("non_blank"))
                .anyMatch(name -> name.contains("blank_pages"));

        List<String> imageEntries = unzipNames(contentService.extractImages(twoPageUpload, "jpg"));
        assertThat(imageEntries).hasSize(1);
        assertThat(imageEntries.get(0)).endsWith(".jpg");

        byte[] noImages = contentService.removeImages(twoPageUpload);
        assertThatThrownBy(() -> contentService.extractImages(
                new MockMultipartFile("fileInput", "noimg.pdf", "application/pdf", noImages), "png"))
                .isInstanceOf(PdfException.class)
                .satisfies(ex -> assertThat(((PdfException) ex).getCode()).isEqualTo("no_images_found"));
    }

    private static List<String> unzipNames(byte[] zipBytes) throws IOException {
        List<String> names = new ArrayList<>();
        try (var zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                names.add(entry.getName());
            }
        }
        return names;
    }
}
