package com.hoamzdev.pdf_tools.pdf.service;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.imageio.ImageIO;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hoamzdev.pdf_tools.common.exception.PdfException;
import com.hoamzdev.pdf_tools.config.properties.LibreOfficeProperties;
import com.hoamzdev.pdf_tools.config.properties.PdfProperties;
import com.hoamzdev.pdf_tools.pdf.dto.PdfDtos.AttachmentInfo;
import com.hoamzdev.pdf_tools.pdf.support.LibreOfficeProcessRunner;
import com.hoamzdev.pdf_tools.pdf.support.LibreOfficeProfileFactory;
import com.hoamzdev.pdf_tools.pdf.support.PageSelectionParser;
import com.hoamzdev.pdf_tools.pdf.support.PdfDocumentLoader;
import com.hoamzdev.pdf_tools.pdf.support.TempWorkspaceService;
import com.hoamzdev.pdf_tools.pdf.support.UploadValidator;
import com.hoamzdev.pdf_tools.pdf.support.ZipOutputService;
import com.hoamzdev.pdf_tools.system.service.FontService;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PdfAttachmentAndConvertServiceTests {
    private static final Path PROJECT_PDF = Path.of("DINH_HUONG_KIEN_TRUC_PROJECT.pdf");
    private static final Path SAMPLE_PDF = Path.of("Sample.pdf");

    @TempDir
    Path tempDir;

    @Test
    void attachmentManagerCrudBatchAndCollisionGuardWork() throws IOException {
        var validator = new UploadValidator();
        var loader = new PdfDocumentLoader(validator);
        var zipService = new ZipOutputService();
        var attachmentService = new PdfAttachmentService(
                loader, validator, zipService, new ObjectMapper());

        byte[] projectBytes = Files.readAllBytes(PROJECT_PDF);
        var pdfUpload = new MockMultipartFile("fileInput", "arch.pdf", "application/pdf", projectBytes);
        var attA = new MockMultipartFile("attachments", "noteA.txt", "text/plain",
                "hello A".getBytes(StandardCharsets.UTF_8));
        var attB = new MockMultipartFile("attachments", "noteB.txt", "text/plain",
                "hello B".getBytes(StandardCharsets.UTF_8));

        byte[] withAtts = attachmentService.addAttachments(pdfUpload, List.of(attA, attB));
        var withAttsUpload = new MockMultipartFile("fileInput", "with-atts.pdf", "application/pdf", withAtts);

        List<AttachmentInfo> listed = attachmentService.listAttachments(withAttsUpload);
        assertThat(listed).extracting(AttachmentInfo::filename).containsExactlyInAnyOrder("noteA.txt", "noteB.txt");

        assertThatThrownBy(() -> attachmentService.renameAttachment(withAttsUpload, "noteA.txt", "noteB.txt"))
                .isInstanceOf(PdfException.class)
                .satisfies(ex -> assertThat(((PdfException) ex).getCode()).isEqualTo("attachment_already_exists"));

        byte[] renamed = attachmentService.renameAttachment(withAttsUpload, "noteA.txt", "noteA-new.txt");
        var renamedUpload = new MockMultipartFile("fileInput", "renamed.pdf", "application/pdf", renamed);
        assertThat(attachmentService.extractSingleAttachment(renamedUpload, "noteA-new.txt").bytes())
                .asString(StandardCharsets.UTF_8).isEqualTo("hello A");

        byte[] batched = attachmentService.applyBatchAttachmentOperations(
                renamedUpload,
                "{\"renames\":[{\"oldName\":\"noteA-new.txt\",\"newName\":\"final.txt\"}],\"deletions\":[\"noteB.txt\",\"missing.txt\"]}",
                null);
        var batchedUpload = new MockMultipartFile("fileInput", "batched.pdf", "application/pdf", batched);
        assertThat(attachmentService.listAttachments(batchedUpload))
                .extracting(AttachmentInfo::filename).containsExactly("final.txt");

        assertThat(unzip(attachmentService.extractAttachments(batchedUpload))).containsKey("final.txt");

        byte[] deleted = attachmentService.deleteAttachment(batchedUpload, "final.txt");
        assertThat(attachmentService.listAttachments(
                new MockMultipartFile("fileInput", "deleted.pdf", "application/pdf", deleted))).isEmpty();
    }

    @Test
    void textTableWordPresentationConversionsProduceValidOutputsOnSampleAndProjectPdf() throws IOException {
        var validator = new UploadValidator();
        var loader = new PdfDocumentLoader(validator);
        var textService = new PdfTextAndTableConvertService(loader, new PageSelectionParser());

        byte[] sampleBytes = Files.readAllBytes(Files.exists(SAMPLE_PDF) ? SAMPLE_PDF : PROJECT_PDF);
        var upload = new MockMultipartFile("fileInput", "sample.pdf", "application/pdf", sampleBytes);

        assertThat(new String(textService.pdfToTextOrRtf(upload, "txt"), StandardCharsets.UTF_8)).isNotBlank();
        assertThat(new String(textService.pdfToTextOrRtf(upload, "rtf"), StandardCharsets.US_ASCII))
                .startsWith("{\\rtf1");
        assertThat(new String(textService.pdfToCsv(upload, "1"), StandardCharsets.UTF_8)).isNotEmpty();
        assertThat(new String(textService.pdfToMarkdown(upload), StandardCharsets.UTF_8)).isNotBlank();
        assertThat(new String(textService.pdfToXml(upload), StandardCharsets.UTF_8)).contains("<document pages=");

        assertThat(unzip(textService.pdfToSpreadsheet(upload, "1"))).containsKey("xl/worksheets/sheet1.xml");
        assertThat(unzip(textService.pdfToWord(upload, "docx"))).containsKey("word/document.xml");
        assertThat(unzip(textService.pdfToPresentation(upload, "pptx"))).containsKey("ppt/slides/slide1.xml");

        assertThatThrownBy(() -> textService.pdfToWord(upload, "odt"))
                .isInstanceOf(PdfException.class)
                .satisfies(ex -> assertThat(((PdfException) ex).getStatus()).isEqualTo(HttpStatus.NOT_IMPLEMENTED));
        assertThatThrownBy(() -> textService.pdfToPresentation(upload, "odp"))
                .isInstanceOf(PdfException.class)
                .satisfies(ex -> assertThat(((PdfException) ex).getStatus()).isEqualTo(HttpStatus.NOT_IMPLEMENTED));
    }

    @Test
    void imageCbzMarkdownAndSvgConversionsWorkWithinMemoryBounds() throws IOException {
        var validator = new UploadValidator();
        var loader = new PdfDocumentLoader(validator);
        var pageParser = new PageSelectionParser();
        var zipService = new ZipOutputService();
        var fontService = new FontService(new PdfProperties(tempDir, List.of()));
        var imgDocService = new PdfImageAndDocumentConvertService(
                loader, validator, pageParser, zipService, fontService);

        byte[] pngBytes = createSamplePng(40, 30, Color.RED);
        var pngUpload = new MockMultipartFile("fileInput", "sample.png", "image/png", pngBytes);

        byte[] imgPdf = imgDocService.imagesToPdf(List.of(pngUpload), "maintainAspectRatio", "grayscale", false);
        try (PDDocument doc = Loader.loadPDF(imgPdf)) {
            assertThat(doc.getNumberOfPages()).isEqualTo(1);
        }

        byte[] projectBytes = Files.readAllBytes(PROJECT_PDF);
        var projectUpload = new MockMultipartFile("fileInput", "arch.pdf", "application/pdf", projectBytes);

        var singleImgResult = imgDocService.pdfToImages(projectUpload, "png", "color", 72, true, "1-2", "single");
        assertThat(ImageIO.read(new ByteArrayInputStream(singleImgResult.bytes()))).isNotNull();

        assertThatThrownBy(() -> imgDocService.pdfToImages(projectUpload, "png", "color", 600, true, "all", "single"))
                .isInstanceOf(PdfException.class)
                .satisfies(ex -> assertThat(((PdfException) ex).getCode()).isEqualTo("image_too_large"));

        assertThatThrownBy(() -> imgDocService.pdfToImages(projectUpload, "webp", "color", 72, true, "1", "multiple"))
                .isInstanceOf(PdfException.class)
                .satisfies(ex -> assertThat(((PdfException) ex).getStatus()).isEqualTo(HttpStatus.NOT_IMPLEMENTED));

        byte[] cbzBytes = imgDocService.pdfToCbz(
                new MockMultipartFile("fileInput", "one.pdf", "application/pdf", imgPdf), 72);
        byte[] cbzBackToPdf = imgDocService.cbzToPdf(
                new MockMultipartFile("fileInput", "comic.cbz", "application/zip", cbzBytes), true);
        try (PDDocument doc = Loader.loadPDF(cbzBackToPdf)) {
            assertThat(doc.getNumberOfPages()).isEqualTo(1);
        }

        var mdUpload = new MockMultipartFile("fileInput", "notes.md", "text/markdown",
                "# Heading\n\nParagraph with **bold** text.\n\n- Item 1\n".getBytes(StandardCharsets.UTF_8));
        try (PDDocument doc = Loader.loadPDF(imgDocService.markdownToPdf(mdUpload))) {
            assertThat(doc.getNumberOfPages()).isEqualTo(1);
        }

        var svgUpload = new MockMultipartFile("fileInput", "icon.svg", "image/svg+xml",
                "<svg viewBox=\"0 0 100 100\"><rect x=\"10\" y=\"10\" width=\"80\" height=\"80\" fill=\"#00ff00\"/></svg>"
                        .getBytes(StandardCharsets.UTF_8));
        var svgResult = imgDocService.svgToPdf(List.of(svgUpload), true);
        try (PDDocument doc = Loader.loadPDF(svgResult.bytes())) {
            assertThat(doc.getNumberOfPages()).isEqualTo(1);
        }
    }

    @Test
    void libreOfficeArgsProfileAndStirlingToggleGuardWorkWithoutSoffice() {
        var props = new LibreOfficeProperties("soffice", 2, Duration.ofSeconds(90), Duration.ofSeconds(30));
        var profileFactory = new LibreOfficeProfileFactory();
        var profile = profileFactory.createIsolatedProfileUri(tempDir);
        assertThat(profile.uri()).startsWith("file:/");
        assertThat(Files.isDirectory(profile.directory())).isTrue();

        var runner = new LibreOfficeProcessRunner(props, new Semaphore(2, true), profileFactory);
        List<String> args = runner.buildArguments(
                profile.uri(), "pdf:writer_pdf_Export", tempDir.resolve("out"), tempDir.resolve("in.docx"));
        assertThat(args).contains("--headless", "--convert-to", "pdf:writer_pdf_Export", "-env:UserInstallation=" + profile.uri());

        var officeService = new OfficeConversionService(
                new UploadValidator(),
                new TempWorkspaceService(new PdfProperties(tempDir, List.of())),
                runner);
        var docx = new MockMultipartFile("fileInput", "doc.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document", new byte[]{1, 2, 3});
        assertThatThrownBy(() -> officeService.convertOfficeToPdf(docx, true))
                .isInstanceOf(PdfException.class)
                .satisfies(ex -> assertThat(((PdfException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    private static byte[] createSamplePng(int w, int h, Color color) throws IOException {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                img.setRGB(x, y, color.getRGB());
            }
        }
        var out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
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
