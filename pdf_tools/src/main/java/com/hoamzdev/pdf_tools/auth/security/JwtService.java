package com.hoamzdev.pdf_tools.auth.security;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;

import javax.crypto.SecretKey;

import com.hoamzdev.pdf_tools.auth.entity.AuthSession;
import com.hoamzdev.pdf_tools.config.properties.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

@Service
public class JwtService {
    private final JwtProperties properties;
    private final Clock clock;
    private final SecretKey key;

    public JwtService(JwtProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
        key = Keys.hmacShaKeyFor(properties.secret().getBytes(StandardCharsets.UTF_8));
    }

    public String issueAccessToken(AuthSession session, Instant issuedAt, Instant expiresAt) {
        return Jwts.builder()
                .issuer(properties.issuer())
                .subject(session.getUser().getId().toString())
                .claim("sid", session.getId())
                .claim("token_type", "access")
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(expiresAt))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    public AccessClaims parseAccessToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(key)
                .requireIssuer(properties.issuer())
                .clock(() -> Date.from(clock.instant()))
                .sig().clear().add(Jwts.SIG.HS256).and()
                .build().parseSignedClaims(token).getPayload();
        String sessionId = claims.get("sid", String.class);
        if (!"access".equals(claims.get("token_type", String.class))
                || claims.getExpiration() == null || sessionId == null || sessionId.isBlank()) {
            throw new JwtException("Invalid access token claims");
        }
        try {
            long userId = Long.parseLong(claims.getSubject());
            if (userId <= 0) throw new NumberFormatException();
            return new AccessClaims(userId, sessionId);
        } catch (NumberFormatException | NullPointerException ex) {
            throw new JwtException("Invalid access token subject");
        }
    }

    public record AccessClaims(long userId, String sessionId) {}
}
