package com.hoamzdev.pdf_tools.auth.security;

import java.security.Principal;

import com.hoamzdev.pdf_tools.auth.entity.AuthSession.AuthenticationType;

public record AuthPrincipal(long userId, String sessionId, String username,
        AuthenticationType authenticationType) implements Principal {
    @Override public String getName() { return username; }
}
