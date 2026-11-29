package com.hoamzdev.pdf_tools.auth.service;

import java.time.Instant;

import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.AuthResponse;

/** Internal result: only response() is serialized to clients; refreshToken() goes into a cookie. */
public record TokenGrant(AuthResponse response, String refreshToken, Instant refreshExpiresAt) {
    @Override public String toString() { return "TokenGrant[REDACTED]"; }
}
