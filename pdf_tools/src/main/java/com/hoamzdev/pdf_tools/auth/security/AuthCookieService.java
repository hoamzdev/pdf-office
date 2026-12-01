package com.hoamzdev.pdf_tools.auth.security;

import java.time.Clock;
import java.time.Duration;

import com.hoamzdev.pdf_tools.auth.service.TokenGrant;
import com.hoamzdev.pdf_tools.config.properties.AuthCookieProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.stereotype.Service;

@Service
public class AuthCookieService {
    public static final String REFRESH_COOKIE = "pdf_refresh";
    private final AuthCookieProperties properties;
    private final CookieCsrfTokenRepository csrf;
    private final Clock clock;

    public AuthCookieService(AuthCookieProperties properties, CookieCsrfTokenRepository csrf, Clock clock) {
        this.properties = properties;
        this.csrf = csrf;
        this.clock = clock;
    }

    public void writeRefresh(HttpServletResponse response, TokenGrant grant) {
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie(grant.refreshToken(),
                Duration.between(clock.instant(), grant.refreshExpiresAt())).toString());
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
    }

    public void clearRefresh(HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie("", Duration.ZERO).toString());
    }

    public void renewCsrf(HttpServletRequest request, HttpServletResponse response) {
        csrf.saveToken(csrf.generateToken(request), request, response);
    }

    public String refreshToken(HttpServletRequest request) {
        if (request.getCookies() == null) return null;
        for (Cookie cookie : request.getCookies()) {
            if (REFRESH_COOKIE.equals(cookie.getName())) return cookie.getValue();
        }
        return null;
    }

    public void clearOAuthSession(HttpServletRequest request, HttpServletResponse response) {
        var session = request.getSession(false);
        if (session != null) session.invalidate();
        String path = request.getContextPath().isEmpty() ? "/" : request.getContextPath();
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from("JSESSIONID", "")
                .path(path).httpOnly(true).secure(properties.secure()).sameSite("Lax")
                .maxAge(Duration.ZERO).build().toString());
    }

    private ResponseCookie refreshCookie(String value, Duration maxAge) {
        return ResponseCookie.from(REFRESH_COOKIE, value).path("/api/v1/auth")
                .httpOnly(true).secure(properties.secure()).sameSite("Lax")
                .maxAge(maxAge.isNegative() ? Duration.ZERO : maxAge).build();
    }
}
