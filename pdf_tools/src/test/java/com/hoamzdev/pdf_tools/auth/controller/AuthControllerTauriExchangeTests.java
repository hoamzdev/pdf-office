package com.hoamzdev.pdf_tools.auth.controller;

import java.time.Instant;

import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.AuthResponse;
import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.SessionResponse;
import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.UserResponse;
import com.hoamzdev.pdf_tools.auth.security.AuthCookieService;
import com.hoamzdev.pdf_tools.auth.security.JwtService;
import com.hoamzdev.pdf_tools.auth.service.AuthService;
import com.hoamzdev.pdf_tools.auth.service.AuthSessionService;
import com.hoamzdev.pdf_tools.auth.service.TauriOAuthCodeService;
import com.hoamzdev.pdf_tools.auth.service.TokenGrant;
import com.hoamzdev.pdf_tools.common.exception.ApiExceptionHandler;
import com.hoamzdev.pdf_tools.common.exception.AuthErrorWriter;
import com.hoamzdev.pdf_tools.config.CorsConfig;
import com.hoamzdev.pdf_tools.config.GoogleOAuthConfig;
import com.hoamzdev.pdf_tools.config.SecurityConfig;
import com.hoamzdev.pdf_tools.config.properties.AuthCookieProperties;
import com.hoamzdev.pdf_tools.config.properties.CorsProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = AuthController.class,
        excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = GoogleOAuthConfig.class))
@Import({
        SecurityConfig.class,
        CorsConfig.class,
        AuthCookieService.class,
        AuthErrorWriter.class,
        ApiExceptionHandler.class,
        TauriOAuthCodeService.class
})
@EnableConfigurationProperties({AuthCookieProperties.class, CorsProperties.class})
@ActiveProfiles("test")
class AuthControllerTauriExchangeTests {

    @Autowired
    MockMvc mvc;

    @Autowired
    TauriOAuthCodeService tauriCodes;

    @MockitoBean
    AuthService authService;

    @MockitoBean
    AuthSessionService sessionService;

    @MockitoBean
    JwtService jwtService;

    @Test
    void exchangesSingleUseCodeForTokenGrantWithoutCsrfOrAuthHeader() throws Exception {
        var grant = new TokenGrant(
                new AuthResponse(
                        new UserResponse("1", "a@b.com", "google_1", "Alice", null, "ROLE_USER", true, false, "OAUTH2", false),
                        new SessionResponse("jwt-exchanged-1", 900)),
                "refresh-token-1234567890123456789012345678901",
                Instant.now().plusSeconds(3600));
        String nonce = "nonce-12345678";
        String code = tauriCodes.issue(grant, nonce);

        mvc.perform(post("/api/v1/auth/oauth2/exchange")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", "Bearer stale-invalid-jwt")
                        .content("{\"code\":\"" + code + "\",\"nonce\":\"" + nonce + "\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.session.access_token").value("jwt-exchanged-1"))
                .andExpect(jsonPath("$.user.email").value("a@b.com"));

        // Replay of the same single-use code is rejected.
        mvc.perform(post("/api/v1/auth/oauth2/exchange")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\",\"nonce\":\"" + nonce + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void wrongNonceConsumesCodeAndRejectsSubsequentRetry() throws Exception {
        var grant = new TokenGrant(
                new AuthResponse(
                        new UserResponse("1", "a@b.com", "google_1", "Alice", null, "ROLE_USER", true, false, "OAUTH2", false),
                        new SessionResponse("jwt-exchanged-2", 900)),
                "refresh-token-2234567890123456789012345678901",
                Instant.now().plusSeconds(3600));
        String code = tauriCodes.issue(grant, "expected-nonce-1");

        mvc.perform(post("/api/v1/auth/oauth2/exchange")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\",\"nonce\":\"wrong-nonce-1\"}"))
                .andExpect(status().isUnauthorized());

        // Even with the right nonce afterwards, the code was burned on mismatch.
        mvc.perform(post("/api/v1/auth/oauth2/exchange")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\",\"nonce\":\"expected-nonce-1\"}"))
                .andExpect(status().isUnauthorized());
    }
}
