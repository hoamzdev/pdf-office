package com.hoamzdev.pdf_tools.auth.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.AuthResponse;
import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.SessionResponse;
import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.UserResponse;
import com.hoamzdev.pdf_tools.common.exception.AuthException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TauriOAuthCodeServiceTests {

    private static final class MutableClock extends Clock {
        private Instant instant;

        MutableClock(Instant initial) { this.instant = initial; }
        void advanceSeconds(long seconds) { instant = instant.plusSeconds(seconds); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return instant; }
    }

    @Test
    void rejectsExpiredAndReplayedCodes() {
        var clock = new MutableClock(Instant.parse("2026-12-01T00:00:00Z"));
        var service = new TauriOAuthCodeService(clock);
        var grant = new TokenGrant(
                new AuthResponse(
                        new UserResponse("1", "a@b.com", "google_1", "Alice", null, "ROLE_USER", true, false, "OAUTH2", false),
                        new SessionResponse("jwt-1", 900)),
                "refresh-1", Instant.parse("2026-12-08T00:00:00Z"));

        String validCode = service.issue(grant, "nonce-abcdef12");
        assertThat(service.consume(validCode, "nonce-abcdef12")).isEqualTo(grant);
        assertThatThrownBy(() -> service.consume(validCode, "nonce-abcdef12")).isInstanceOf(AuthException.class);

        String expiredCode = service.issue(grant, "nonce-abcdef34");
        clock.advanceSeconds(121);
        assertThatThrownBy(() -> service.consume(expiredCode, "nonce-abcdef34")).isInstanceOf(AuthException.class);
    }
}
