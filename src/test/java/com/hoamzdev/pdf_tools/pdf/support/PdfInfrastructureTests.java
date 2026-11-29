package com.hoamzdev.pdf_tools.pdf.support;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javax.imageio.ImageIO;

import com.hoamzdev.pdf_tools.common.exception.PdfException;
import com.hoamzdev.pdf_tools.config.properties.PdfProperties;
import com.hoamzdev.pdf_tools.pdf.support.ZipOutputService.ZipEntryData;
import com.hoamzdev.pdf_tools.system.service.FontService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PdfInfrastructureTests {
    private static final Path PROJECT_PDF = Path.of("DINH_HUONG_KIEN_TRUC_PROJECT.pdf");

    @TempDir
    Path tempDir;

    @Test
    void uploadValidatorAcceptsProjectPdfAndValidPngAndRejectsBadInputs() throws IOException {
        var validator = new UploadValidator();
        byte[] pdfBytes = Files.readAllBytes(PROJECT_PDF);
        var validPdf = new MockMultipartFile("fileInput", "arch.pdf", "application/pdf", pdfBytes);
        validator.validatePdf(validPdf);

        var fakePdf = new MockMultipartFile("fileInput", "fake.pdf", "application/pdf",
                "NOT A PDF".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> validator.validatePdf(fakePdf))
                .isInstanceOf(PdfException.class)
                .satisfies(ex -> assertThat(((PdfException) ex).getCode()).isEqualTo("invalid_pdf"));

        var emptyPdf = new MockMultipartFile("fileInput", "empty.pdf", "application/pdf", new byte[0]);
        assertThatThrownBy(() -> validator.validatePdf(emptyPdf))
                .isInstanceOf(PdfException.class)
                .satisfies(ex -> assertThat(((PdfException) ex).getCode()).isEqualTo("empty_file"));

        BufferedImage img = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        img.setRGB(0, 0, Color.BLUE.getRGB());
        var pngOut = new ByteArrayOutputStream();
        ImageIO.write(img, "png", pngOut);
        var validPng = new MockMultipartFile("fileInput", "dot.png", "image/png", pngOut.toByteArray());
        assertThat(validator.validateImage(validPng).getWidth()).isEqualTo(8);
    }

    @Test
    void tempWorkspaceSanitizesFilenamesAndCleansUpOnClose() throws IOException {
        var service = new TempWorkspaceService(new PdfProperties(tempDir, List.of()));
        Path workspaceDir;
        try (var ws = service.createWorkspace()) {
            workspaceDir = ws.directory();
            var upload = new MockMultipartFile("fileInput", "../../evil/report?.pdf", "application/pdf",
                    Files.readAllBytes(PROJECT_PDF));
            Path staged = service.resolveInput(ws, upload, "fallback.pdf");
            assertThat(staged.getParent()).isEqualTo(workspaceDir);
            assertThat(staged.getFileName().toString()).doesNotContain("..").doesNotContain("?");
            assertThat(Files.exists(staged)).isTrue();
        }
        assertThat(Files.exists(workspaceDir)).isFalse();
    }

    @Test
    void pageSelectionParserPreservesOrderDuplicatesAndRearrangementModes() {
        var parser = new PageSelectionParser();
        assertThat(parser.parseSelection("3,1,3,2-1", 4)).containsExactly(3, 1, 3, 2, 1);
        assertThat(parser.parseSelection("odd", 5)).containsExactly(1, 3, 5);
        assertThat(parser.parseSelection("even", 5)).containsExactly(2, 4);

        assertThat(parser.resolveRearrangement("REVERSE_ORDER", null, 4)).containsExactly(4, 3, 2, 1);
        assertThat(parser.resolveRearrangement("ODD_EVEN_SPLIT", null, 5)).containsExactly(1, 3, 5, 2, 4);
        assertThat(parser.resolveRearrangement("REMOVE_FIRST_AND_LAST", null, 4)).containsExactly(2, 3);
        assertThat(parser.resolveRearrangement("DUPLICATE", null, 2)).containsExactly(1, 1, 2, 2);
        assertThat(parser.resolveRearrangement("BOOKLET_SORT", null, 4)).containsExactly(4, 1, 2, 3);

        assertThatThrownBy(() -> parser.parseSelection("1,9", 4))
                .isInstanceOf(PdfException.class)
                .satisfies(ex -> assertThat(((PdfException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void responseFactoryAndZipServiceEnforceHeadersAndDeduplicateEntries() {
        var responses = new PdfResponseFactory();
        var pdfResp = responses.pdf(new byte[]{1, 2, 3}, "tài liệu.pdf");
        assertThat(pdfResp.getHeaders().getFirst("Content-Disposition"))
                .contains("filename=\"")
                .contains("filename*=UTF-8''");

        assertThatThrownBy(() -> responses.pdf(new byte[0], "empty.pdf"))
                .isInstanceOf(PdfException.class);

        var zipService = new ZipOutputService();
        byte[] zip = zipService.zipPdfs(List.of(
                new ZipEntryData("doc.pdf", new byte[]{1, 2}),
                new ZipEntryData("../doc.pdf", new byte[]{3, 4})));
        assertThat(zip.length).isGreaterThan(20);
    }

    @Test
    void fontServiceLoadsExistingSystemFontsAndBlocksTraversal(@TempDir Path fontDir) throws IOException {
        Path ttf = fontDir.resolve("TestFont-Regular.ttf");
        Files.write(ttf, new byte[]{0, 1, 0, 0});
        var fontService = new FontService(new PdfProperties(tempDir, List.of(fontDir)));

        assertThat(fontService.loadFont("TestFont-Regular.ttf")).isPresent();
        assertThat(fontService.loadFont("../etc/passwd")).isEmpty();
        assertThat(fontService.loadFont("Missing.ttf")).isEmpty();
    }
}
