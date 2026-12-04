package com.hoamzdev.pdf_tools.auth.security;

import java.io.IOException;
import java.util.List;
import java.util.Set;

import com.hoamzdev.pdf_tools.auth.service.AuthSessionService;
import com.hoamzdev.pdf_tools.common.exception.AuthErrorWriter;
import com.hoamzdev.pdf_tools.common.exception.AuthException;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private static final Set<String> CREDENTIAL_ENDPOINTS = Set.of(
            "/api/v1/auth/login", "/api/v1/auth/register", "/api/v1/auth/refresh",
            "/api/v1/auth/oauth2/exchange");
    private static final Set<String> OPTIONAL_AUTH = Set.of(
            "/api/v1/auth/logout", "/api/v1/auth/csrf", "/api/v1/info/status",
            "/api/v1/config/app-config", "/api/v1/proprietary/ui-data/login", "/api/v1/ui-data/footer-info");
    private final JwtService jwt;
    private final AuthSessionService sessions;
    private final AuthErrorWriter errors;

    public JwtAuthenticationFilter(JwtService jwt, AuthSessionService sessions, AuthErrorWriter errors) {
        this.jwt = jwt;
        this.sessions = sessions;
        this.errors = errors;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return "OPTIONS".equals(request.getMethod()) || CREDENTIAL_ENDPOINTS.contains(path(request));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            try {
                String token = header.substring(7);
                if (token.length() > 8192) throw new JwtException("Access token is too long");
                var claims = jwt.parseAccessToken(token);
                var session = sessions.validateAccessSession(claims.userId(), claims.sessionId());
                var user = session.getUser();
                var principal = new AuthPrincipal(user.getId(), session.getId(), user.getUsername(),
                        session.getAuthenticationType());
                var authentication = UsernamePasswordAuthenticationToken.authenticated(principal, null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name())));
                var context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(authentication);
                SecurityContextHolder.setContext(context);
            } catch (JwtException | AuthException | IllegalArgumentException ex) {
                SecurityContextHolder.clearContext();
                // A stale localStorage token must not block login bootstrap, refresh, or logout.
                if (!OPTIONAL_AUTH.contains(path(request))) {
                    response.setHeader("WWW-Authenticate", "Bearer");
                    errors.write(response, HttpStatus.UNAUTHORIZED, "invalid_session", "Please sign in again.");
                    return;
                }
            }
        }
        chain.doFilter(request, response);
    }

    public static String path(HttpServletRequest request) {
        return request.getRequestURI().substring(request.getContextPath().length());
    }
}
