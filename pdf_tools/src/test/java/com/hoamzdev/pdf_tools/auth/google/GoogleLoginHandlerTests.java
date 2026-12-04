package com.hoamzdev.pdf_tools.auth.google;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.AuthResponse;
import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.SessionResponse;
import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.UserResponse;
import com.hoamzdev.pdf_tools.auth.security.AuthCookieService;
import com.hoamzdev.pdf_tools.auth.service.AuthService;
import com.hoamzdev.pdf_tools.auth.service.TauriOAuthCodeService;
import com.hoamzdev.pdf_tools.auth.service.TokenGrant;
import com.hoamzdev.pdf_tools.common.exception.AuthException;
import com.hoamzdev.pdf_tools.config.properties.GoogleAuthProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GoogleLoginHandlerTests {

    private AuthService auth;
    private AuthCookieService cookies;
    private TauriOAuthCodeService tauriCodes;
    private GoogleLoginHandler handler;

    @BeforeEach
    void setUp() {
        auth = mock(AuthService.class);
        cookies = mock(AuthCookieService.class);
        tauriCodes = new TauriOAuthCodeService(Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"), ZoneOffset.UTC));
        var props = new GoogleAuthProperties("cid", "csec",
                URI.create("https://api.example.com/login/oauth2/code/google"),
                URI.create("https://app.example.com"));
        handler = new GoogleLoginHandler(auth, cookies, props, tauriCodes);
    }

    @Test
    void webSuccessRedirectsToFrontendCallbackWithFragment() throws Exception {
        OidcUser oidc = mock(OidcUser.class);
        var token = new OAuth2AuthenticationToken(oidc, List.of(new SimpleGrantedAuthority("ROLE_USER")), "google");
        var grant = new TokenGrant(
                new AuthResponse(new UserResponse("1", "a@b.com", "google_1", "Alice", null, "ROLE_USER", true, false, "OAUTH2", false),
                        new SessionResponse("jwt-web-123", 900)),
                "refresh-1", Instant.now().plusSeconds(3600));
        when(auth.loginWithGoogle(oidc)).thenReturn(grant);

        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();

        handler.onAuthenticationSuccess(request, response, token);

        verify(cookies).writeRefresh(response, grant);
        verify(cookies).renewCsrf(request, response);
        verify(cookies).clearOAuthSession(request, response);
        assertThat(response.getRedirectedUrl()).isEqualTo("https://app.example.com/auth/callback");
    }

    @Test
    void tauriSuccessRendersDeepLinkCallbackWithOneTimeCodeAndNoAccessToken() throws Exception {
        OidcUser oidc = mock(OidcUser.class);
        var token = new OAuth2AuthenticationToken(oidc, List.of(new SimpleGrantedAuthority("ROLE_USER")), "google");
        var grant = new TokenGrant(
                new AuthResponse(new UserResponse("1", "a@b.com", "google_1", "Alice", null, "ROLE_USER", true, false, "OAUTH2", false),
                        new SessionResponse("jwt-tauri-456", 900)),
                "refresh-2", Instant.now().plusSeconds(3600));
        when(auth.loginWithGoogle(oidc)).thenReturn(grant);

        var request = new MockHttpServletRequest();
        var session = request.getSession(true);
        String nonce = "12345678-abcd-4000-8000-1234567890ab";
        session.setAttribute(GoogleLoginHandler.TAURI_FLOW_ATTR, Boolean.TRUE);
        session.setAttribute(GoogleLoginHandler.TAURI_NONCE_ATTR, nonce);
        var response = new MockHttpServletResponse();

        handler.onAuthenticationSuccess(request, response, token);

        verify(cookies, never()).writeRefresh(response, grant);
        verify(cookies).clearOAuthSession(request, response);
        assertThat(response.getStatus()).isEqualTo(200);
        String html = response.getContentAsString();
        assertThat(html)
                .contains("hvhpdf-local-client://auth/callback#type=sso-selfhosted&amp;code=")
                .contains("&amp;nonce=" + nonce)
                .doesNotContain("access_token")
                .doesNotContain("jwt-tauri-456");

        Matcher matcher = Pattern.compile("code=([A-Za-z0-9_-]+)&amp;nonce=").matcher(html);
        assertThat(matcher.find()).isTrue();
        String code = matcher.group(1);
        assertThat(tauriCodes.consume(code, nonce)).isEqualTo(grant);
        assertThatThrownBy(() -> tauriCodes.consume(code, nonce)).isInstanceOf(AuthException.class);
    }

    @Test
    void tauriFailureRendersErrorDeepLink() throws Exception {
        var request = new MockHttpServletRequest();
        var session = request.getSession(true);
        session.setAttribute(GoogleLoginHandler.TAURI_FLOW_ATTR, Boolean.TRUE);
        session.setAttribute(GoogleLoginHandler.TAURI_NONCE_ATTR, "12345678-abcd-4000-8000-1234567890ab");
        var response = new MockHttpServletResponse();

        handler.onAuthenticationFailure(request, response, new BadCredentialsException("bad"));

        verify(cookies).clearOAuthSession(request, response);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString())
                .contains("hvhpdf-local-client://auth/callback#type=sso-error&amp;error=Google%20sign-in%20failed.%20Please%20try%20again.");
    }
}
