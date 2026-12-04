package com.hoamzdev.pdf_tools.config;

import java.time.Clock;
import java.util.Set;

import com.hoamzdev.pdf_tools.auth.security.CsrfCookieFilter;
import com.hoamzdev.pdf_tools.auth.security.JwtAuthenticationFilter;
import com.hoamzdev.pdf_tools.auth.security.JwtService;
import com.hoamzdev.pdf_tools.auth.service.AuthSessionService;
import com.hoamzdev.pdf_tools.common.exception.AuthErrorWriter;
import com.hoamzdev.pdf_tools.config.properties.AuthCookieProperties;
import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.context.NullSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
public class SecurityConfig {
    private static final Set<String> COOKIE_AUTH_POSTS = Set.of(
            "/api/v1/auth/login", "/api/v1/auth/register", "/api/v1/auth/refresh", "/api/v1/auth/logout");

    @Bean
    @Order(2)
    SecurityFilterChain apiSecurityFilterChain(HttpSecurity http, JwtService jwt,
            AuthSessionService sessions, AuthErrorWriter errors, CookieCsrfTokenRepository csrf) throws Exception {
        return http
                .cors(Customizer.withDefaults())
                .csrf(config -> config.csrfTokenRepository(csrf)
                        // FE sends the raw cookie token in a header; no server-rendered forms.
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler())
                        .requireCsrfProtectionMatcher(request -> "POST".equals(request.getMethod())
                                && COOKIE_AUTH_POSTS.contains(JwtAuthenticationFilter.path(request))))
                .sessionManagement(config -> config.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .securityContext(config -> config.securityContextRepository(new NullSecurityContextRepository()))
                .requestCache(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class)
                // Only in this chain; never registered as a second servlet-container filter.
                .addFilterBefore(new JwtAuthenticationFilter(jwt, sessions, errors), UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(config -> config
                        .authenticationEntryPoint((request, response, ex) -> {
                            response.setHeader("WWW-Authenticate", "Bearer");
                            errors.write(response, HttpStatus.UNAUTHORIZED, "invalid_session", "Please sign in again.");
                        })
                        .accessDeniedHandler((request, response, ex) -> errors.write(response, HttpStatus.FORBIDDEN,
                                ex instanceof CsrfException ? "invalid_csrf" : "access_denied",
                                ex instanceof CsrfException ? "CSRF token is missing or invalid." : "Access denied.")))
                .authorizeHttpRequests(requests -> requests
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**",
                                "/api/v1/info/status", "/api/v1/auth/csrf", "/api/v1/config/app-config",
                                "/api/v1/proprietary/ui-data/login", "/api/v1/ui-data/footer-info", "/fonts/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login", "/api/v1/auth/register",
                                "/api/v1/auth/register/otp",
                                "/api/v1/auth/refresh", "/api/v1/auth/logout",
                                "/api/v1/auth/oauth2/exchange").permitAll()
                        .requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/v3/api-docs.yaml",
                                "/swagger-ui.html", "/swagger-ui/**").permitAll()
                        .anyRequest().authenticated())
                .build();
    }

    @Bean
    CookieCsrfTokenRepository csrfTokenRepository(AuthCookieProperties properties) {
        var repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookiePath("/");
        repository.setCookieCustomizer(cookie -> cookie.secure(properties.secure()).sameSite("Lax"));
        return repository;
    }

    @Bean
    PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }

    @Bean
    Clock authClock() { return Clock.systemUTC(); }
}
