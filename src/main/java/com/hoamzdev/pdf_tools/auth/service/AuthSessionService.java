package com.hoamzdev.pdf_tools.auth.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;

import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.AuthResponse;
import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.SessionResponse;
import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.UserResponse;
import com.hoamzdev.pdf_tools.auth.entity.AuthSession;
import com.hoamzdev.pdf_tools.auth.entity.AuthSession.AuthenticationType;
import com.hoamzdev.pdf_tools.auth.entity.RefreshToken;
import com.hoamzdev.pdf_tools.auth.entity.User;
import com.hoamzdev.pdf_tools.auth.repository.AuthSessionRepository;
import com.hoamzdev.pdf_tools.auth.repository.RefreshTokenRepository;
import com.hoamzdev.pdf_tools.auth.repository.UserRepository;
import com.hoamzdev.pdf_tools.auth.security.JwtService;
import com.hoamzdev.pdf_tools.auth.security.AuthPrincipal;
import com.hoamzdev.pdf_tools.common.exception.AuthException;
import com.hoamzdev.pdf_tools.config.properties.JwtProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthSessionService {
    private final AuthSessionRepository sessions;
    private final RefreshTokenRepository refreshTokens;
    private final UserRepository users;
    private final JwtService jwt;
    private final JwtProperties properties;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public AuthSessionService(AuthSessionRepository sessions, RefreshTokenRepository refreshTokens,
            UserRepository users, JwtService jwt, JwtProperties properties, Clock clock) {
        this.sessions = sessions;
        this.refreshTokens = refreshTokens;
        this.users = users;
        this.jwt = jwt;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public TokenGrant create(User user, AuthenticationType type) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        AuthSession session = sessions.save(new AuthSession(user, type, now, now.plus(properties.refreshTokenTtl())));
        return issue(session, now);
    }

    // Replay revocation must commit even though the caller receives an authentication error.
    @Transactional(noRollbackFor = AuthException.class)
    public TokenGrant rotate(String rawToken) {
        String hash = checkedHash(rawToken);
        String sessionId = refreshTokens.findSessionIdByHash(hash).orElseThrow(AuthException::unauthorized);
        AuthSession session = lockSession(sessionId);
        RefreshToken token = refreshTokens.lockByHash(hash).orElseThrow(AuthException::unauthorized);
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        if (token.isRevoked() || !token.getExpiresAt().isAfter(now)
                || !session.isActive(now) || !session.getUser().isEnabled()) {
            session.revoke();
            refreshTokens.revokeSessionTokens(sessionId);
            throw AuthException.unauthorized();
        }
        token.revoke();
        return issue(session, now);
    }

    @Transactional
    public void logout(String rawToken, AuthPrincipal principal) {
        String target = principal != null ? principal.sessionId()
                : isTokenShapeValid(rawToken) ? refreshTokens.findSessionIdByHash(hash(rawToken)).orElse(null) : null;
        if (target != null && sessions.findUserId(target).isPresent()) {
            String sessionId = target;
            AuthSession session = lockSession(sessionId);
            session.revoke();
            refreshTokens.revokeSessionTokens(sessionId);
        }
    }

    @Transactional
    public void revokeAllForUser(long userId) {
        sessions.revokeAllForUser(userId);
        refreshTokens.revokeAllForUser(userId);
    }

    @Transactional(readOnly = true)
    public AuthSession validateAccessSession(long userId, String sessionId) {
        AuthSession session = sessions.findWithUserById(sessionId).orElseThrow(AuthException::unauthorized);
        if (session.getUser().getId() != userId || !session.isActive(clock.instant())
                || !session.getUser().isEnabled()) {
            throw AuthException.unauthorized();
        }
        return session;
    }

    private AuthSession lockSession(String id) {
        // Every mutation locks user -> session -> refresh token, avoiding reversed lock ordering.
        long userId = sessions.findUserId(id).orElseThrow(AuthException::unauthorized);
        users.lockById(userId).orElseThrow(AuthException::unauthorized);
        return sessions.lockById(id).orElseThrow(AuthException::unauthorized);
    }

    private TokenGrant issue(AuthSession session, Instant now) {
        Instant expiresAt = now.plus(properties.accessTokenTtl());
        if (expiresAt.isAfter(session.getExpiresAt())) expiresAt = session.getExpiresAt();
        long expiresIn = Duration.between(now, expiresAt).getSeconds();
        if (expiresIn <= 0) throw AuthException.unauthorized();
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        refreshTokens.save(new RefreshToken(session, hash(raw), now));
        String access = jwt.issueAccessToken(session, now, expiresAt);
        return new TokenGrant(new AuthResponse(UserResponse.from(session.getUser(), session.getAuthenticationType()),
                new SessionResponse(access, expiresIn)), raw, session.getExpiresAt());
    }

    private static boolean isTokenShapeValid(String token) {
        return token != null && token.matches("[A-Za-z0-9_-]{43}");
    }

    private static String checkedHash(String token) {
        if (!isTokenShapeValid(token)) throw AuthException.unauthorized();
        return hash(token);
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }
}
