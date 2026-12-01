package com.hoamzdev.pdf_tools.pdf.controller;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Semaphore;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hoamzdev.pdf_tools.common.exception.ApiExceptionHandler;
import com.hoamzdev.pdf_tools.config.properties.LibreOfficeProperties;
import com.hoamzdev.pdf_tools.config.properties.PdfProperties;
import com.hoamzdev.pdf_tools.pdf.service.OfficeConversionService;
import com.hoamzdev.pdf_tools.pdf.service.PdfAttachmentService;
import com.hoamzdev.pdf_tools.pdf.service.PdfContentService;
import com.hoamzdev.pdf_tools.pdf.service.PdfImageAndDocumentConvertService;
import com.hoamzdev.pdf_tools.pdf.service.PdfPageService;
import com.hoamzdev.pdf_tools.pdf.service.PdfSecurityService;
import com.hoamzdev.pdf_tools.pdf.service.PdfSplitService;
import com.hoamzdev.pdf_tools.pdf.service.PdfTextAndTableConvertService;
import com.hoamzdev.pdf_tools.pdf.support.LibreOfficeProcessRunner;
import com.hoamzdev.pdf_tools.pdf.support.LibreOfficeProfileFactory;
import com.hoamzdev.pdf_tools.pdf.support.PageSelectionParser;
import com.hoamzdev.pdf_tools.pdf.support.PdfDocumentLoader;
import com.hoamzdev.pdf_tools.pdf.support.PdfResponseFactory;
import com.hoamzdev.pdf_tools.pdf.support.TempWorkspaceService;
import com.hoamzdev.pdf_tools.pdf.support.UploadValidator;
import com.hoamzdev.pdf_tools.pdf.support.ZipOutputService;
import com.hoamzdev.pdf_tools.system.controller.FontController;
import com.hoamzdev.pdf_tools.system.service.FontService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PdfControllersWebMvcTests {
    private static final Path PROJECT_PDF = Path.of("DINH_HUONG_KIEN_TRUC_PROJECT.pdf");

    @TempDir
    Path tempDir;

    private MockMvc mvc;
    private byte[] projectPdfBytes;

    @BeforeEach
    void setUp() throws Exception {
        projectPdfBytes = Files.readAllBytes(PROJECT_PDF);
        Path fontFile = tempDir.resolve("LiberationSans-Regular.ttf");
        Files.write(fontFile, new byte[]{0, 1, 0, 0, 0, 1});

        var pdfProps = new PdfProperties(tempDir, List.of(tempDir));
        var loProps = new LibreOfficeProperties("soffice", 2, Duration.ofSeconds(90), Duration.ofSeconds(30));
        var validator = new UploadValidator();
        var loader = new PdfDocumentLoader(validator);
        var pageParser = new PageSelectionParser();
        var responses = new PdfResponseFactory();
        var zipService = new ZipOutputService();
        var workspaceService = new TempWorkspaceService(pdfProps);
        var fontService = new FontService(pdfProps);

        var pageService = new PdfPageService(loader, validator, pageParser);
        var splitService = new PdfSplitService(loader, pageParser, zipService);
        var contentService = new PdfContentService(loader, pageParser, zipService, workspaceService);
        var securityService = new PdfSecurityService(loader, validator, fontService);
        var attachmentService = new PdfAttachmentService(
                loader, validator, zipService, new ObjectMapper());
        var textService = new PdfTextAndTableConvertService(loader, pageParser);
        var imgDocService = new PdfImageAndDocumentConvertService(
                loader, validator, pageParser, zipService, fontService);
        var officeService = new OfficeConversionService(
                validator, workspaceService,
                new LibreOfficeProcessRunner(loProps, new Semaphore(2, true), new LibreOfficeProfileFactory()));

        mvc = MockMvcBuilders.standaloneSetup(
                        new FontController(fontService),
                        new PdfGeneralController(pageService, splitService, contentService, responses),
                        new PdfMiscController(contentService, attachmentService, responses),
                        new PdfSecurityController(securityService, responses),
                        new PdfConvertController(officeService, imgDocService, textService, responses))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void fontEndpointServesFontBytesAndRejectsMissing() throws Exception {
        mvc.perform(get("/fonts/LiberationSans-Regular.ttf"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("font/ttf"))
                .andExpect(header().string("Cache-Control", containsString("public")));

        mvc.perform(get("/fonts/DoesNotExist.ttf"))
                .andExpect(status().isNotFound());
    }

    @Test
    void mergeAndSplitEndpointsReturnPdfAndZipWithDispositionHeaders() throws Exception {
        var file1 = new MockMultipartFile("fileInput", "doc1.pdf", "application/pdf", projectPdfBytes);
        var file2 = new MockMultipartFile("fileInput", "doc2.pdf", "application/pdf", projectPdfBytes);

        mvc.perform(multipart("/api/v1/general/merge-pdfs")
                        .file(file1)
                        .file(file2)
                        .param("sortType", "orderProvided")
                        .param("generateToc", "true"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string("Content-Disposition", containsString("filename=\"merged.pdf\"")));

        mvc.perform(multipart("/api/v1/general/split-pages")
                        .file(file1)
                        .param("pageNumbers", "1"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/zip"))
                .andExpect(header().string("Content-Disposition", containsString(".zip\"")));
    }

    @Test
    void autoRotateReturnsDryRunJsonAndListAttachmentsReturnsRootArray() throws Exception {
        var file = new MockMultipartFile("fileInput", "arch.pdf", "application/pdf", projectPdfBytes);

        mvc.perform(multipart("/api/v1/misc/auto-rotate-pdf")
                        .file(file)
                        .param("detectionMode", "auto")
                        .param("dryRun", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPages").isNumber())
                .andExpect(jsonPath("$.pages[0].pageNumber").value(1));

        mvc.perform(multipart("/api/v1/misc/list-attachments").file(file))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }

    @Test
    void invalidPdfAndUnsupportedFormatsReturnProblemDetailJson() throws Exception {
        var invalidFile = new MockMultipartFile("fileInput", "bad.pdf", "application/pdf",
                "not-a-pdf".getBytes(StandardCharsets.UTF_8));
        mvc.perform(multipart("/api/v1/general/rotate-pdf")
                        .file(invalidFile)
                        .param("angle", "90"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("invalid_pdf"))
                .andExpect(jsonPath("$.message").isNotEmpty());

        var validFile = new MockMultipartFile("fileInput", "arch.pdf", "application/pdf", projectPdfBytes);
        mvc.perform(multipart("/api/v1/convert/pdf/word")
                        .file(validFile)
                        .param("outputFormat", "odt"))
                .andExpect(status().isNotImplemented())
                .andExpect(jsonPath("$.errorCode").value("unsupported_word_format"));
    }
}
