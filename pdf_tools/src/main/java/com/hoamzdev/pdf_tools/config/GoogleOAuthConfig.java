package com.hoamzdev.pdf_tools.config;

import java.net.URI;

import com.hoamzdev.pdf_tools.auth.google.GoogleLoginHandler;
import com.hoamzdev.pdf_tools.config.properties.GoogleAuthProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;

@Configuration(proxyBeanMethods = false)
public class GoogleOAuthConfig {
    @Bean
    ClientRegistrationRepository googleClientRegistrationRepository(GoogleAuthProperties properties) {
        validatePublicUrl(properties.frontendUrl());
        validatePublicUrl(properties.redirectUri());
        boolean hasId = !properties.clientId().isBlank();
        boolean hasSecret = !properties.clientSecret().isBlank();
        if (hasId != hasSecret) {
            throw new IllegalStateException("Google OAuth requires both client ID and client secret.");
        }
        if (!hasId) return registrationId -> null;
        ClientRegistration google = CommonOAuth2Provider.GOOGLE.getBuilder("google")
                .clientId(properties.clientId()).clientSecret(properties.clientSecret())
                .redirectUri(properties.redirectUri().toString()).build();
        return new InMemoryClientRegistrationRepository(google);
    }

    @Bean
    @Order(1)
    SecurityFilterChain googleSecurityFilterChain(HttpSecurity http, ClientRegistrationRepository registrations,
            GoogleLoginHandler handler, GoogleAuthProperties properties) throws Exception {
        return http
                .securityMatcher("/oauth2/**", "/login/oauth2/**")
                // OAuth GET callbacks are protected by the authorization request's state and OIDC nonce.
                .csrf(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(config -> config.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .securityContext(config -> config.securityContextRepository(new RequestAttributeSecurityContextRepository()))
                .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
                .oauth2Login(oauth -> oauth
                        .clientRegistrationRepository(registrations)
                        .authorizedClientRepository(new DiscardingAuthorizedClientRepository())
                        .authorizationEndpoint(endpoint -> endpoint
                                .authorizationRequestResolver(new TauriAwareAuthorizationRequestResolver(registrations)))
                        .loginPage(properties.frontendUrl().toString().replaceAll("/+$", "") + "/login")
                        .successHandler(handler).failureHandler(handler))
                .build();
    }

    private static void validatePublicUrl(URI uri) {
        boolean http = "http".equalsIgnoreCase(uri.getScheme());
        boolean https = "https".equalsIgnoreCase(uri.getScheme());
        boolean local = "localhost".equalsIgnoreCase(uri.getHost()) || "127.0.0.1".equals(uri.getHost())
                || "[::1]".equals(uri.getHost()) || "::1".equals(uri.getHost());
        if ((!https && !(http && local)) || uri.getHost() == null || uri.getUserInfo() != null
                || uri.getQuery() != null || uri.getFragment() != null) {
            throw new IllegalStateException("OAuth URLs must be absolute HTTPS URLs (HTTP is allowed for localhost only).");
        }
    }

    /** Preserves desktop Tauri deep-link state across the Google OAuth2 redirect. */
    private static final class TauriAwareAuthorizationRequestResolver implements OAuth2AuthorizationRequestResolver {
        private final DefaultOAuth2AuthorizationRequestResolver delegate;

        TauriAwareAuthorizationRequestResolver(ClientRegistrationRepository registrations) {
            delegate = new DefaultOAuth2AuthorizationRequestResolver(
                    registrations, OAuth2AuthorizationRequestRedirectFilter.DEFAULT_AUTHORIZATION_REQUEST_BASE_URI);
        }

        @Override
        public OAuth2AuthorizationRequest resolve(HttpServletRequest request) {
            return recordTauriContext(request, delegate.resolve(request));
        }

        @Override
        public OAuth2AuthorizationRequest resolve(HttpServletRequest request, String clientRegistrationId) {
            return recordTauriContext(request, delegate.resolve(request, clientRegistrationId));
        }

        private static OAuth2AuthorizationRequest recordTauriContext(
                HttpServletRequest request, OAuth2AuthorizationRequest authRequest) {
            if (authRequest == null) {
                return null;
            }
            if ("1".equals(request.getParameter("tauri"))) {
                var session = request.getSession(true);
                session.setAttribute(GoogleLoginHandler.TAURI_FLOW_ATTR, Boolean.TRUE);
                String nonce = request.getParameter("nonce");
                if (GoogleLoginHandler.isValidTauriNonce(nonce)) {
                    session.setAttribute(GoogleLoginHandler.TAURI_NONCE_ATTR, nonce);
                } else {
                    session.removeAttribute(GoogleLoginHandler.TAURI_NONCE_ATTR);
                }
            } else {
                var session = request.getSession(false);
                if (session != null) {
                    session.removeAttribute(GoogleLoginHandler.TAURI_FLOW_ATTR);
                    session.removeAttribute(GoogleLoginHandler.TAURI_NONCE_ATTR);
                }
            }
            return authRequest;
        }
    }

    /** Google API access/refresh tokens are not needed for application sign-in. */
    private static final class DiscardingAuthorizedClientRepository implements OAuth2AuthorizedClientRepository {
        @Override
        public <T extends OAuth2AuthorizedClient> T loadAuthorizedClient(String id, Authentication principal,
                HttpServletRequest request) { return null; }

        @Override
        public void saveAuthorizedClient(OAuth2AuthorizedClient client, Authentication principal,
                HttpServletRequest request, HttpServletResponse response) {}

        @Override
        public void removeAuthorizedClient(String id, Authentication principal,
                HttpServletRequest request, HttpServletResponse response) {}
    }
}
