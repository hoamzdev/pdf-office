package com.hoamzdev.pdf_tools.auth.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "auth_sessions")
public class AuthSession {
    public enum AuthenticationType { WEB, OAUTH2 }

    @Id
    @Column(length = 36, columnDefinition = "char(36)")
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "authentication_type", nullable = false, length = 20)
    private AuthenticationType authenticationType;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(nullable = false)
    private boolean revoked;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AuthSession() {}

    public AuthSession(User user, AuthenticationType type, Instant now, Instant expiresAt) {
        id = UUID.randomUUID().toString();
        this.user = user;
        authenticationType = type;
        createdAt = now;
        this.expiresAt = expiresAt;
    }

    public String getId() { return id; }
    public User getUser() { return user; }
    public AuthenticationType getAuthenticationType() { return authenticationType; }
    public Instant getExpiresAt() { return expiresAt; }
    public boolean isRevoked() { return revoked; }
    public boolean isActive(Instant now) { return !revoked && expiresAt.isAfter(now); }
    public void revoke() { revoked = true; }
}
