package com.hoamzdev.pdf_tools.config;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import com.hoamzdev.pdf_tools.auth.entity.AuthSession;
import com.hoamzdev.pdf_tools.auth.entity.AuthSession.AuthenticationType;
import com.hoamzdev.pdf_tools.auth.entity.User;
import com.hoamzdev.pdf_tools.auth.security.JwtService;
import com.hoamzdev.pdf_tools.auth.security.JwtService.AccessClaims;
import com.hoamzdev.pdf_tools.auth.service.AuthSessionService;
import com.hoamzdev.pdf_tools.common.exception.ApiExceptionHandler;
import com.hoamzdev.pdf_tools.common.exception.AuthErrorWriter;
import com.hoamzdev.pdf_tools.common.exception.AuthException;
import com.hoamzdev.pdf_tools.config.properties.AuthCookieProperties;
import com.hoamzdev.pdf_tools.config.properties.CorsProperties;
import com.hoamzdev.pdf_tools.config.properties.PdfProperties;
import com.hoamzdev.pdf_tools.pdf.controller.PdfConvertController;
import com.hoamzdev.pdf_tools.pdf.controller.PdfGeneralController;
import com.hoamzdev.pdf_tools.pdf.controller.PdfMiscController;
import com.hoamzdev.pdf_tools.pdf.controller.PdfSecurityController;
import com.hoamzdev.pdf_tools.pdf.dto.PdfDtos.AutoRotateReport;
import com.hoamzdev.pdf_tools.pdf.service.OfficeConversionService;
import com.hoamzdev.pdf_tools.pdf.service.PdfAttachmentService;
import com.hoamzdev.pdf_tools.pdf.service.PdfContentService;
import com.hoamzdev.pdf_tools.pdf.service.PdfImageAndDocumentConvertService;
import com.hoamzdev.pdf_tools.pdf.service.PdfPageService;
import com.hoamzdev.pdf_tools.pdf.service.PdfSecurityService;
import com.hoamzdev.pdf_tools.pdf.service.PdfSplitService;
import com.hoamzdev.pdf_tools.pdf.service.PdfTextAndTableConvertService;
import com.hoamzdev.pdf_tools.pdf.support.PdfDocumentLoader;
import com.hoamzdev.pdf_tools.pdf.support.PdfResponseFactory;
import com.hoamzdev.pdf_tools.pdf.support.UploadValidator;
import com.hoamzdev.pdf_tools.system.controller.FontController;
import com.hoamzdev.pdf_tools.system.service.FontService;
import com.hoamzdev.pdf_tools.system.service.FontService.FontAsset;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = {
                FontController.class,
                PdfGeneralController.class,
                PdfMiscController.class,
                PdfSecurityController.class,
                PdfConvertController.class
        },
        excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = GoogleOAuthConfig.class))
@Import({
        SecurityConfig.class,
        CorsConfig.class,
        AuthErrorWriter.class,
        ApiExceptionHandler.class,
        PdfResponseFactory.class,
        UploadValidator.class,
        PdfDocumentLoader.class,
        PdfSecurityService.class
})
@EnableConfigurationProperties({AuthCookieProperties.class, CorsProperties.class, PdfProperties.class})
@ActiveProfiles("test")
class PdfAccessControlSecurityTests {
    private static final Path PROJECT_PDF = Path.of("DINH_HUONG_KIEN_TRUC_PROJECT.pdf");

    @Autowired
    MockMvc mvc;

    @MockitoBean
    JwtService jwtService;

    @MockitoBean
    AuthSessionService sessionService;

    @MockitoBean
    FontService fontService;

    @MockitoBean
    PdfPageService pageService;

    @MockitoBean
    PdfSplitService splitService;

    @MockitoBean
    PdfContentService contentService;

    @MockitoBean
    PdfAttachmentService attachmentService;

    @MockitoBean
    OfficeConversionService officeService;

    @MockitoBean
    PdfImageAndDocumentConvertService imageAndDocService;

    @MockitoBean
    PdfTextAndTableConvertService textAndTableService;

    private byte[] pdfBytes;

    @BeforeEach
    void setUp() throws Exception {
        pdfBytes = Files.readAllBytes(PROJECT_PDF);

        when(fontService.loadFont("LiberationSans-Regular.ttf"))
                .thenReturn(Optional.of(new FontAsset(new byte[]{0, 1, 0, 0}, MediaType.parseMediaType("font/ttf"))));
        when(attachmentService.listAttachments(any())).thenReturn(List.of());
        when(contentService.analyzePageOrientation(any(), any(), any(), any(), any()))
                .thenReturn(new AutoRotateReport(List.of(), 1, 0, 0, 0, 0, 1));
        when(textAndTableService.pdfToTextOrRtf(any(), any())).thenReturn("hello".getBytes(StandardCharsets.UTF_8));
        when(pageService.rotatePages(any(), any(int.class), any())).thenReturn(pdfBytes);
        when(officeService.convertOfficeToPdf(any(), any())).thenReturn(pdfBytes);
    }

    @Test
    void viewerFontEndpointIsAccessibleWithoutAuthentication() throws Exception {
        mvc.perform(get("/fonts/LiberationSans-Regular.ttf"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("font/ttf"));
    }

    @Test
    void allPdfToolEndpointsRequireAuthenticationWhenAnonymous() throws Exception {
        var file = new MockMultipartFile("fileInput", "doc.pdf", "application/pdf", pdfBytes);
        var att = new MockMultipartFile("attachments", "a.txt", "text/plain", "hi".getBytes(StandardCharsets.UTF_8));

        for (String endpoint : List.of(
                "/api/v1/general/merge-pdfs",
                "/api/v1/general/rearrange-pages",
                "/api/v1/general/remove-pages",
                "/api/v1/general/rotate-pdf",
                "/api/v1/general/crop",
                "/api/v1/general/scale-pages",
                "/api/v1/general/multi-page-layout",
                "/api/v1/general/booklet-imposition",
                "/api/v1/general/pdf-to-single-page",
                "/api/v1/general/remove-image-pdf",
                "/api/v1/general/split-pages",
                "/api/v1/general/split-pdf-by-sections",
                "/api/v1/general/split-by-size-or-count",
                "/api/v1/general/split-pdf-by-chapters",
                "/api/v1/general/split-for-poster-print",
                "/api/v1/misc/add-page-numbers",
                "/api/v1/misc/remove-blanks",
                "/api/v1/misc/extract-images",
                "/api/v1/misc/compress-pdf",
                "/api/v1/misc/auto-rotate-pdf",
                "/api/v1/misc/list-attachments",
                "/api/v1/misc/rename-attachment",
                "/api/v1/misc/delete-attachment",
                "/api/v1/misc/extract-attachments",
                "/api/v1/misc/extract-single-attachment",
                "/api/v1/misc/batch-process-attachments",
                "/api/v1/security/prepare-pdf-session",
                "/api/v1/security/add-password",
                "/api/v1/security/remove-password",
                "/api/v1/security/add-watermark",
                "/api/v1/convert/file/pdf",
                "/api/v1/convert/img/pdf",
                "/api/v1/convert/pdf/img",
                "/api/v1/convert/pdf/text",
                "/api/v1/convert/pdf/word",
                "/api/v1/convert/pdf/presentation",
                "/api/v1/convert/pdf/csv",
                "/api/v1/convert/pdf/xlsx",
                "/api/v1/convert/pdf/markdown",
                "/api/v1/convert/pdf/xml",
                "/api/v1/convert/svg/pdf",
                "/api/v1/convert/markdown/pdf",
                "/api/v1/convert/cbz/pdf",
                "/api/v1/convert/pdf/cbz")) {
            mvc.perform(multipart(endpoint).file(file))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string("WWW-Authenticate", "Bearer"))
                    .andExpect(jsonPath("$.errorCode").value("invalid_session"));
        }

        mvc.perform(multipart("/api/v1/misc/add-attachments").file(file).file(att))
                .andExpect(status().isUnauthorized());

        mvc.perform(multipart("/api/v1/security/restore-pdf-protection")
                        .file(file)
                        .file(new MockMultipartFile("sourceFile", "src.pdf", "application/pdf", pdfBytes)))
                .andExpect(status().isUnauthorized());

        mvc.perform(multipart("/api/v1/security/prepare-pdf-session")
                        .file(file)
                        .param("endpoint", "view-pdf"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("invalid_session"));

        verifyNoInteractions(pageService, splitService, contentService, attachmentService,
                officeService, imageAndDocService, textAndTableService);
    }

    @Test
    void authenticatedUserCanAccessPdfToolEndpoints() throws Exception {
        mockValidBearerToken("valid-token");
        var file = new MockMultipartFile("fileInput", "doc.pdf", "application/pdf", pdfBytes);

        mvc.perform(multipart("/api/v1/misc/list-attachments")
                        .file(file)
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk());

        mvc.perform(multipart("/api/v1/convert/pdf/text")
                        .file(file)
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk());

        mvc.perform(multipart("/api/v1/general/rotate-pdf")
                        .file(file)
                        .param("angle", "90")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk());

        mvc.perform(multipart("/api/v1/convert/file/pdf")
                        .file(new MockMultipartFile("fileInput", "doc.docx", "application/octet-stream", new byte[]{1, 2}))
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk());
    }

    @Test
    void staleOrRevokedBearerTokenOnPdfEndpointsReturnsUnauthorized() throws Exception {
        var file = new MockMultipartFile("fileInput", "doc.pdf", "application/pdf", pdfBytes);
        when(jwtService.parseAccessToken("stale-token")).thenThrow(new JwtException("expired"));
        when(jwtService.parseAccessToken("revoked-token")).thenReturn(new AccessClaims(1L, "sid-1"));
        when(sessionService.validateAccessSession(1L, "sid-1")).thenThrow(AuthException.unauthorized());

        mvc.perform(multipart("/api/v1/convert/pdf/text")
                        .file(file)
                        .header("Authorization", "Bearer stale-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(jsonPath("$.errorCode").value("invalid_session"));

        mvc.perform(multipart("/api/v1/general/merge-pdfs")
                        .file(file)
                        .header("Authorization", "Bearer revoked-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("invalid_session"));
    }

    private void mockValidBearerToken(String token) {
        var user = new User("viewer_editor", "user@example.com", "hash");
        ReflectionTestUtils.setField(user, "id", 42L);
        var session = mock(AuthSession.class);
        when(session.getId()).thenReturn("sid-42");
        when(session.getUser()).thenReturn(user);
        when(session.getAuthenticationType()).thenReturn(AuthenticationType.WEB);
        when(jwtService.parseAccessToken(token)).thenReturn(new AccessClaims(42L, "sid-42"));
        when(sessionService.validateAccessSession(42L, "sid-42")).thenReturn(session);
    }
}
