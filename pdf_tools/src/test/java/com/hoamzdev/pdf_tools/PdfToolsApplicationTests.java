package com.hoamzdev.pdf_tools;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class PdfToolsApplicationTests {

    @Container
    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4");

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MockMvc mvc;

    @Test
    void migratesAuthSchemaOnMySql() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM refresh_tokens", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM oauth_identities", Long.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT success FROM flyway_schema_history WHERE version = '1'", Boolean.class)).isTrue();
        assertThat(jdbc.queryForObject(
                "SELECT success FROM flyway_schema_history WHERE version = '2'", Boolean.class)).isTrue();
    }

    @Test
    void supportsPasswordlessGoogleUsersAndCascadesTheirIdentityOnDelete() {
        jdbc.update("INSERT INTO users (username, email) VALUES (?, ?)",
                "google-schema-test", "google-schema-test@example.com");
        Long userId = jdbc.queryForObject("SELECT id FROM users WHERE username = ?", Long.class,
                "google-schema-test");
        try {
            jdbc.update("INSERT INTO oauth_identities (user_id, provider, provider_subject) VALUES (?, ?, ?)",
                    userId, "GOOGLE", "google-schema-test-subject");
            assertThat(jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class,
                    userId)).isNull();
        } finally {
            jdbc.update("DELETE FROM users WHERE id = ?", userId);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM oauth_identities WHERE user_id = ?", Long.class,
                userId)).isZero();
    }

    @Test
    void healthAndViewerBootstrapEndpointsArePublicWhilePdfEndpointsRequireAuthentication() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/config/app-config")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/general/merge-pdfs"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist("Set-Cookie"));

        byte[] projectPdf = Files.readAllBytes(Path.of("DINH_HUONG_KIEN_TRUC_PROJECT.pdf"));
        var file = new MockMultipartFile("fileInput", "arch.pdf", "application/pdf", projectPdf);
        mvc.perform(multipart("/api/v1/misc/list-attachments").file(file))
                .andExpect(status().isUnauthorized());
        mvc.perform(multipart("/api/v1/convert/pdf/text").file(file))
                .andExpect(status().isUnauthorized());
        mvc.perform(multipart("/api/v1/general/rotate-pdf").file(file).param("angle", "90"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void allowsConfiguredFrontendPreflight() throws Exception {
        mvc.perform(options("/api/v1/general/merge-pdfs")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "authorization,content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
    }

    @Test
    void rejectsUnknownFrontendOrigin() throws Exception {
        mvc.perform(options("/api/v1/general/merge-pdfs")
                        .header("Origin", "https://unconfigured.example")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());
    }

}
