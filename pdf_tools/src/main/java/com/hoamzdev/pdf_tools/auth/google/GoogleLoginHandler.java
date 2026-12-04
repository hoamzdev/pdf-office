package com.hoamzdev.pdf_tools.auth.google;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import com.hoamzdev.pdf_tools.auth.security.AuthCookieService;
import com.hoamzdev.pdf_tools.auth.service.AuthService;
import com.hoamzdev.pdf_tools.auth.service.TauriOAuthCodeService;
import com.hoamzdev.pdf_tools.common.exception.AuthException;
import com.hoamzdev.pdf_tools.config.properties.GoogleAuthProperties;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

@Component
public class GoogleLoginHandler implements AuthenticationSuccessHandler, AuthenticationFailureHandler {
    public static final String TAURI_FLOW_ATTR = "hvh.oauth.tauri.flow";
    public static final String TAURI_NONCE_ATTR = "hvh.oauth.tauri.nonce";
    private static final String TAURI_DEEP_LINK_CALLBACK = "hvhpdf-local-client://auth/callback";
    private static final Pattern VALID_TAURI_NONCE = Pattern.compile("[A-Za-z0-9_-]{8,128}");

    private final AuthService auth;
    private final AuthCookieService cookies;
    private final GoogleAuthProperties properties;
    private final TauriOAuthCodeService tauriCodes;

    public GoogleLoginHandler(AuthService auth, AuthCookieService cookies, GoogleAuthProperties properties,
            TauriOAuthCodeService tauriCodes) {
        this.auth = auth;
        this.cookies = cookies;
        this.properties = properties;
        this.tauriCodes = tauriCodes;
    }

    public static boolean isValidTauriNonce(String nonce) {
        return nonce != null && VALID_TAURI_NONCE.matcher(nonce).matches();
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
            Authentication authentication) throws IOException, ServletException {
        TauriContext tauri = readTauriContext(request);
        if (!(authentication instanceof OAuth2AuthenticationToken oauth)
                || !"google".equals(oauth.getAuthorizedClientRegistrationId())
                || !(oauth.getPrincipal() instanceof OidcUser google)) {
            fail(request, response, tauri, "Google sign-in failed. Please try again.");
            return;
        }
        try {
            if (tauri.enabled() && !isValidTauriNonce(tauri.nonce())) {
                fail(request, response, tauri, "Invalid desktop authentication state.");
                return;
            }
            // Spring's OIDC provider has already verified signature, issuer, audience, nonce and state.
            var grant = auth.loginWithGoogle(google);
            if (tauri.enabled()) {
                String code = tauriCodes.issue(grant, tauri.nonce());
                cookies.clearOAuthSession(request, response);
                SecurityContextHolder.clearContext();
                String deepLink = TAURI_DEEP_LINK_CALLBACK
                        + "#type=sso-selfhosted&code="
                        + UriUtils.encodeQueryParam(code, StandardCharsets.UTF_8)
                        + "&nonce="
                        + UriUtils.encodeQueryParam(tauri.nonce(), StandardCharsets.UTF_8);
                writeTauriRedirectPage(response, deepLink, false,
                        "Signed in to HVH PDF",
                        "You can close this browser window and return to HVH PDF Desktop.");
                return;
            }
            cookies.writeRefresh(response, grant);
            cookies.renewCsrf(request, response);
            cookies.clearOAuthSession(request, response);
            SecurityContextHolder.clearContext();
            response.setHeader("Referrer-Policy", "no-referrer");
            response.sendRedirect(frontend("/auth/callback"));
        } catch (AuthException ex) {
            fail(request, response, tauri, ex.getMessage());
        } catch (DataIntegrityViolationException ex) {
            fail(request, response, tauri, "This account already exists. Sign in using its existing method.");
        }
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException exception) throws IOException {
        // Provider exception descriptions can contain credentials; expose only a fixed message.
        fail(request, response, readTauriContext(request), "Google sign-in failed. Please try again.");
    }

    private void fail(HttpServletRequest request, HttpServletResponse response, TauriContext tauri, String message)
            throws IOException {
        cookies.clearOAuthSession(request, response);
        SecurityContextHolder.clearContext();
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        if (tauri.enabled()) {
            String deepLink = TAURI_DEEP_LINK_CALLBACK
                    + "#type=sso-error&error="
                    + UriUtils.encodeQueryParam(message, StandardCharsets.UTF_8);
            writeTauriRedirectPage(response, deepLink, true, "Google sign-in failed", message);
            return;
        }
        response.sendRedirect(UriComponentsBuilder.fromUriString(frontend("/login"))
                .queryParam("error", message).build().encode().toUriString());
    }

    private static TauriContext readTauriContext(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session == null) {
            return new TauriContext(false, null);
        }
        boolean enabled = Boolean.TRUE.equals(session.getAttribute(TAURI_FLOW_ATTR));
        Object nonceAttr = session.getAttribute(TAURI_NONCE_ATTR);
        String nonce = nonceAttr instanceof String value ? value : null;
        return new TauriContext(enabled, nonce);
    }

    private static void writeTauriRedirectPage(HttpServletResponse response, String deepLink, boolean isError,
            String heading, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType(MediaType.TEXT_HTML_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        String escapedHref = HtmlUtils.htmlEscape(deepLink);
        String escapedHeading = HtmlUtils.htmlEscape(heading);
        String escapedMessage = HtmlUtils.htmlEscape(message);
        String accentColor = isError ? "#d32f2f" : "#2563eb";
        String html = """
                <!doctype html>
                <html lang="en">
                <head>
                  <meta charset="utf-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1" />
                  <title>%s</title>
                  <style>
                    body { font-family: system-ui, -apple-system, sans-serif; background: #f8fafc; color: #0f172a; display: flex; align-items: center; justify-content: center; min-height: 100vh; margin: 0; padding: 16px; }
                    .card { background: #fff; border: 1px solid #e2e8f0; border-radius: 12px; padding: 28px; max-width: 420px; width: 100%%; text-align: center; box-shadow: 0 4px 16px rgba(15, 23, 42, 0.08); }
                    h1 { font-size: 18px; margin: 0 0 10px; color: %s; }
                    p { font-size: 14px; color: #475569; margin: 0 0 20px; line-height: 1.5; }
                    a.btn { display: inline-block; background: %s; color: #fff; text-decoration: none; padding: 10px 18px; border-radius: 8px; font-size: 14px; font-weight: 500; }
                  </style>
                </head>
                <body>
                  <div class="card">
                    <h1>%s</h1>
                    <p>%s</p>
                    <a id="open-app" class="btn" href="%s">Open HVH PDF Desktop</a>
                  </div>
                  <script>
                    (function () {
                      var link = document.getElementById("open-app");
                      if (link && link.href) {
                        window.location.replace(link.href);
                      }
                    })();
                  </script>
                </body>
                </html>
                """.formatted(escapedHeading, accentColor, accentColor, escapedHeading, escapedMessage, escapedHref);
        response.getWriter().write(html);
    }

    private String frontend(String path) {
        return properties.frontendUrl().toString().replaceAll("/+$", "") + path;
    }

    private record TauriContext(boolean enabled, String nonce) {}
}
