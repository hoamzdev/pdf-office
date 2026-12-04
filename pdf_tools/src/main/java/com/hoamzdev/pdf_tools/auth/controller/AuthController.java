package com.hoamzdev.pdf_tools.auth.controller;

import java.util.Map;

import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.AuthResponse;
import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.LoginRequest;
import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.MeResponse;
import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.OtpSendResponse;
import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.RegisterRequest;
import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.SendOtpRequest;
import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.TauriOAuthExchangeRequest;
import com.hoamzdev.pdf_tools.auth.security.AuthCookieService;
import com.hoamzdev.pdf_tools.auth.security.AuthPrincipal;
import com.hoamzdev.pdf_tools.auth.service.AuthService;
import com.hoamzdev.pdf_tools.auth.service.AuthSessionService;
import com.hoamzdev.pdf_tools.auth.service.EmailOtpService;
import com.hoamzdev.pdf_tools.auth.service.TauriOAuthCodeService;
import com.hoamzdev.pdf_tools.auth.service.TokenGrant;
import com.hoamzdev.pdf_tools.common.exception.AuthException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final AuthService auth;
    private final AuthSessionService sessions;
    private final AuthCookieService cookies;
    private final TauriOAuthCodeService tauriCodes;
    private final EmailOtpService emailOtpService;

    public AuthController(AuthService auth, AuthSessionService sessions, AuthCookieService cookies,
            TauriOAuthCodeService tauriCodes, EmailOtpService emailOtpService) {
        this.auth = auth;
        this.sessions = sessions;
        this.cookies = cookies;
        this.tauriCodes = tauriCodes;
        this.emailOtpService = emailOtpService;
    }

    @GetMapping("/csrf")
    public Map<String, String> csrf(CsrfToken csrf, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return Map.of("headerName", csrf.getHeaderName(), "token", csrf.getToken());
    }

    @PostMapping(value = "/register/otp", consumes = MediaType.APPLICATION_JSON_VALUE)
    public OtpSendResponse sendRegisterOtp(@Valid @RequestBody SendOtpRequest body) {
        return emailOtpService.sendRegistrationOtp(body.email());
    }

    @PostMapping(value = "/register", consumes = MediaType.APPLICATION_JSON_VALUE)
    public AuthResponse register(@Valid @RequestBody RegisterRequest body,
            HttpServletRequest request, HttpServletResponse response) {
        return completeLogin(auth.register(body), request, response);
    }

    @PostMapping(value = "/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    public AuthResponse login(@Valid @RequestBody LoginRequest body,
            HttpServletRequest request, HttpServletResponse response) {
        return completeLogin(auth.login(body), request, response);
    }

    @PostMapping(value = "/oauth2/exchange", consumes = MediaType.APPLICATION_JSON_VALUE)
    public AuthResponse exchangeTauriOAuthCode(@Valid @RequestBody TauriOAuthExchangeRequest body,
            HttpServletRequest request, HttpServletResponse response) {
        return completeLogin(tauriCodes.consume(body.code(), body.nonce()), request, response);
    }

    @GetMapping("/me")
    public MeResponse me(@AuthenticationPrincipal AuthPrincipal principal, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return new MeResponse(auth.me(principal));
    }

    @PostMapping("/refresh")
    public AuthResponse refresh(HttpServletRequest request, HttpServletResponse response) {
        try {
            TokenGrant grant = sessions.rotate(cookies.refreshToken(request));
            cookies.writeRefresh(response, grant);
            return grant.response();
        } catch (AuthException ex) {
            cookies.clearRefresh(response);
            throw ex;
        }
    }

    @PostMapping("/logout")
    public Map<String, Boolean> logout(@AuthenticationPrincipal AuthPrincipal principal,
            HttpServletRequest request, HttpServletResponse response) {
        sessions.logout(cookies.refreshToken(request), principal);
        cookies.clearRefresh(response);
        cookies.renewCsrf(request, response);
        response.setHeader("Cache-Control", "no-store");
        return Map.of("success", true);
    }

    private AuthResponse completeLogin(TokenGrant grant, HttpServletRequest request, HttpServletResponse response) {
        cookies.writeRefresh(response, grant);
        cookies.renewCsrf(request, response);
        return grant.response();
    }
}
