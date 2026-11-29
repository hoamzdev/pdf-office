package com.hoamzdev.pdf_tools.auth.google;

import java.io.IOException;

import com.hoamzdev.pdf_tools.auth.security.AuthCookieService;
import com.hoamzdev.pdf_tools.auth.service.AuthService;
import com.hoamzdev.pdf_tools.common.exception.AuthException;
import com.hoamzdev.pdf_tools.config.properties.GoogleAuthProperties;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

@Component
public class GoogleLoginHandler implements AuthenticationSuccessHandler, AuthenticationFailureHandler {
    private final AuthService auth;
    private final AuthCookieService cookies;
    private final GoogleAuthProperties properties;

    public GoogleLoginHandler(AuthService auth, AuthCookieService cookies, GoogleAuthProperties properties) {
        this.auth = auth;
        this.cookies = cookies;
        this.properties = properties;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
            Authentication authentication) throws IOException, ServletException {
        if (!(authentication instanceof OAuth2AuthenticationToken oauth)
                || !"google".equals(oauth.getAuthorizedClientRegistrationId())
                || !(oauth.getPrincipal() instanceof OidcUser google)) {
            fail(request, response, "Google sign-in failed. Please try again.");
            return;
        }
        try {
            // Spring's OIDC provider has already verified signature, issuer, audience, nonce and state.
            var grant = auth.loginWithGoogle(google);
            cookies.writeRefresh(response, grant);
            cookies.renewCsrf(request, response);
            cookies.clearOAuthSession(request, response);
            SecurityContextHolder.clearContext();
            response.setHeader("Referrer-Policy", "no-referrer");
            response.sendRedirect(frontend("/auth/callback") + "#access_token=" + grant.response().session().accessToken());
        } catch (AuthException ex) {
            fail(request, response, ex.getMessage());
        } catch (DataIntegrityViolationException ex) {
            fail(request, response, "This account already exists. Sign in using its existing method.");
        }
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException exception) throws IOException {
        // Provider exception descriptions can contain credentials; expose only a fixed message.
        fail(request, response, "Google sign-in failed. Please try again.");
    }

    private void fail(HttpServletRequest request, HttpServletResponse response, String message) throws IOException {
        cookies.clearOAuthSession(request, response);
        SecurityContextHolder.clearContext();
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.sendRedirect(UriComponentsBuilder.fromUriString(frontend("/login"))
                .queryParam("error", message).build().encode().toUriString());
    }

    private String frontend(String path) {
        return properties.frontendUrl().toString().replaceAll("/+$", "") + path;
    }
}
