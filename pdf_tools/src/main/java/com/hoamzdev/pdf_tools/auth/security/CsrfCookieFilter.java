package com.hoamzdev.pdf_tools.auth.security;

import java.io.IOException;
import java.util.Set;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.filter.OncePerRequestFilter;

/** Materialize a CSRF cookie on bootstrap; protected POSTs also load it through CsrfFilter. */
public class CsrfCookieFilter extends OncePerRequestFilter {
    private static final Set<String> BOOTSTRAP = Set.of(
            "/api/v1/auth/csrf", "/api/v1/proprietary/ui-data/login");

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !BOOTSTRAP.contains(JwtAuthenticationFilter.path(request));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        CsrfToken token = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
        if (token != null) token.getToken();
        chain.doFilter(request, response);
    }
}
