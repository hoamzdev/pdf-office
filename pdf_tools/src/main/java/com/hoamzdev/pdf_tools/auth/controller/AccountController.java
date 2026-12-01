package com.hoamzdev.pdf_tools.auth.controller;

import java.util.Map;

import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.AccountResponse;
import com.hoamzdev.pdf_tools.auth.security.AuthCookieService;
import com.hoamzdev.pdf_tools.auth.security.AuthPrincipal;
import com.hoamzdev.pdf_tools.auth.service.AuthService;
import com.hoamzdev.pdf_tools.common.exception.AuthException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AccountController {
    private final AuthService auth;
    private final AuthCookieService cookies;

    public AccountController(AuthService auth, AuthCookieService cookies) {
        this.auth = auth;
        this.cookies = cookies;
    }

    @GetMapping("/api/v1/proprietary/ui-data/account")
    public AccountResponse account(@AuthenticationPrincipal AuthPrincipal principal, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return auth.account(principal);
    }

    @PostMapping(value = "/api/v1/user/change-password", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Boolean> changePassword(@AuthenticationPrincipal AuthPrincipal principal,
            @RequestParam String currentPassword, @RequestParam String newPassword,
            HttpServletRequest request, HttpServletResponse response) {
        auth.changePassword(principal, currentPassword, newPassword);
        cookies.clearRefresh(response);
        cookies.renewCsrf(request, response);
        response.setHeader("Cache-Control", "no-store");
        return Map.of("success", true);
    }

    @PostMapping(value = "/api/v1/user/change-password-on-login", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Boolean> changePasswordOnLogin(@AuthenticationPrincipal AuthPrincipal principal,
            @RequestParam String currentPassword, @RequestParam String newPassword,
            @RequestParam String confirmPassword, HttpServletRequest request, HttpServletResponse response) {
        if (!newPassword.equals(confirmPassword)) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "password_mismatch", "Password confirmation does not match.");
        }
        return changePassword(principal, currentPassword, newPassword, request, response);
    }

    @PostMapping(value = "/api/v1/user/change-username", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Boolean> changeUsername(@AuthenticationPrincipal AuthPrincipal principal,
            @RequestParam String currentPasswordChangeUsername, @RequestParam String newUsername,
            HttpServletResponse response) {
        auth.changeUsername(principal, currentPasswordChangeUsername, newUsername);
        response.setHeader("Cache-Control", "no-store");
        return Map.of("success", true);
    }
}
