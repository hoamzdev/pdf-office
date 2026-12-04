package com.hoamzdev.pdf_tools.auth.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.hoamzdev.pdf_tools.common.exception.AuthException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Short-lived, single-use authorization code store for desktop Tauri OAuth callbacks.
 * Keeps JWT access tokens out of deep-link URLs by issuing a one-time code exchanged over POST.
 */
@Service
public class TauriOAuthCodeService {
    private static final Duration CODE_TTL = Duration.ofMinutes(2);
    private static final int MAX_PENDING = 10_000;

    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, PendingGrant> pending = new ConcurrentHashMap<>();

    public TauriOAuthCodeService(Clock clock) {
        this.clock = clock;
    }

    public String issue(TokenGrant grant, String nonce) {
        if (grant == null || nonce == null || nonce.isBlank()) {
            throw new IllegalArgumentException("Tauri OAuth grant and nonce must be present.");
        }
        Instant now = clock.instant();
        if (pending.size() >= MAX_PENDING) {
            pending.entrySet().removeIf(entry -> !entry.getValue().expiresAt().isAfter(now));
            if (pending.size() >= MAX_PENDING) {
                throw new AuthException(HttpStatus.SERVICE_UNAVAILABLE, "too_many_pending_logins",
                        "Too many pending desktop sign-ins. Please try again.");
            }
        }
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String rawCode = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        pending.put(sha256Hex(rawCode), new PendingGrant(grant, nonce, now.plus(CODE_TTL)));
        return rawCode;
    }

    public TokenGrant consume(String rawCode, String nonce) {
        if (!isCodeShapeValid(rawCode) || nonce == null || nonce.isBlank()) {
            throw AuthException.unauthorized();
        }
        // Always consume on lookup so a guessed/leaked code cannot be brute-forced against nonce.
        PendingGrant entry = pending.remove(sha256Hex(rawCode));
        Instant now = clock.instant();
        if (entry == null || !entry.expiresAt().isAfter(now)) {
            throw AuthException.unauthorized();
        }
        if (!MessageDigest.isEqual(
                entry.nonce().getBytes(StandardCharsets.UTF_8),
                nonce.getBytes(StandardCharsets.UTF_8))) {
            throw AuthException.unauthorized();
        }
        return entry.grant();
    }

    private static boolean isCodeShapeValid(String code) {
        return code != null && code.matches("[A-Za-z0-9_-]{32,128}");
    }

    private static String sha256Hex(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }

    private record PendingGrant(TokenGrant grant, String nonce, Instant expiresAt) {
        @Override
        public String toString() { return "PendingGrant[REDACTED]"; }
    }
}
