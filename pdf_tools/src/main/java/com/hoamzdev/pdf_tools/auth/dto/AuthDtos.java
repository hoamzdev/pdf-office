package com.hoamzdev.pdf_tools.auth.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.hoamzdev.pdf_tools.auth.entity.AuthSession.AuthenticationType;
import com.hoamzdev.pdf_tools.auth.entity.User;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class AuthDtos {
    private AuthDtos() {}

    public record LoginRequest(
            @NotBlank @Size(max = 191) String username,
            @NotBlank @Size(max = 256) String password,
            @Size(max = 20) String mfaCode) {
        @Override public String toString() { return "LoginRequest[REDACTED]"; }
    }

    public record SendOtpRequest(
            @NotBlank @Email @Size(max = 191) String email) {}

    public record OtpSendResponse(String email, long expiresInSeconds, long resendCooldownSeconds) {}

    public record RegisterRequest(
            @Size(max = 64) String username,
            @NotBlank @Email @Size(max = 191) String email,
            @NotBlank @Size(min = 7, max = 72) String password,
            @NotBlank @Pattern(regexp = "\\d{6}") String otpCode) {
        @Override public String toString() { return "RegisterRequest[REDACTED]"; }
    }

    public record UserResponse(String id, String email, String username, String displayName, String avatarUrl,
            String role, boolean enabled, boolean isFirstLogin, String authenticationType, boolean portalAccess) {
        public static UserResponse from(User user, AuthenticationType type) {
            return new UserResponse(user.getId().toString(), user.getEmail(), user.getUsername(),
                    user.getDisplayName(), user.getAvatarUrl(), "ROLE_" + user.getRole().name(),
                    user.isEnabled(), false, type.name(), false);
        }
    }

    public record SessionResponse(@JsonProperty("access_token") String accessToken,
            @JsonProperty("expires_in") long expiresIn) {
        @Override public String toString() { return "SessionResponse[REDACTED]"; }
    }

    public record AuthResponse(UserResponse user, SessionResponse session) {}
    public record MeResponse(UserResponse user) {}

    public record AccountResponse(String username, String displayName, String avatarUrl, String role, String settings,
            boolean changeCredsFlag, @JsonProperty("oAuth2Login") boolean oauth2Login,
            boolean saml2Login, boolean mfaEnabled, boolean mfaRequired) {}

    public record TauriOAuthExchangeRequest(
            @NotBlank @Size(max = 128) String code,
            @NotBlank @Size(max = 128) String nonce) {
        @Override public String toString() { return "TauriOAuthExchangeRequest[REDACTED]"; }
    }
}
