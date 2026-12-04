package com.hoamzdev.pdf_tools.auth.service;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.AccountResponse;
import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.LoginRequest;
import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.RegisterRequest;
import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.UserResponse;
import com.hoamzdev.pdf_tools.auth.entity.AuthSession.AuthenticationType;
import com.hoamzdev.pdf_tools.auth.entity.OAuthIdentity;
import com.hoamzdev.pdf_tools.auth.entity.User;
import com.hoamzdev.pdf_tools.auth.repository.OAuthIdentityRepository;
import com.hoamzdev.pdf_tools.auth.repository.UserRepository;
import com.hoamzdev.pdf_tools.auth.security.AuthPrincipal;
import com.hoamzdev.pdf_tools.common.exception.AuthException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
    private final UserRepository users;
    private final OAuthIdentityRepository identities;
    private final AuthSessionService sessions;
    private final PasswordEncoder passwords;
    private final String dummyHash;

    public AuthService(UserRepository users, OAuthIdentityRepository identities,
            AuthSessionService sessions, PasswordEncoder passwords) {
        this.users = users;
        this.identities = identities;
        this.sessions = sessions;
        this.passwords = passwords;
        dummyHash = passwords.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public TokenGrant register(RegisterRequest request) {
        validateNewPassword(request.password());
        String username = request.username().trim();
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (users.existsByUsernameIgnoreCase(username) || users.existsByEmailIgnoreCase(email)) {
            throw new AuthException(HttpStatus.CONFLICT, "account_exists", "Username or email is already registered.");
        }
        User user = users.saveAndFlush(new User(username, email, passwords.encode(request.password())));
        return sessions.create(user, AuthenticationType.WEB);
    }

    @Transactional
    public TokenGrant login(LoginRequest request) {
        User user = users.lockByLogin(request.username().trim()).orElse(null);
        String hash = user == null || user.getPasswordHash() == null ? dummyHash : user.getPasswordHash();
        boolean matches = request.password().getBytes(StandardCharsets.UTF_8).length <= 72
                && passwords.matches(request.password(), hash);
        if (user == null || user.getPasswordHash() == null || !user.isEnabled() || !matches) {
            throw new AuthException(HttpStatus.UNAUTHORIZED, "invalid_credentials", "Invalid username or password.");
        }
        return sessions.create(user, AuthenticationType.WEB);
    }

    @Transactional
    public TokenGrant loginWithGoogle(OidcUser google) {
        String subject = google.getSubject();
        String email = google.getEmail();
        if (subject == null || subject.isBlank() || subject.length() > 255
                || !Boolean.TRUE.equals(google.getEmailVerified())
                || email == null || email.isBlank() || email.length() > 191) {
            throw new AuthException(HttpStatus.UNAUTHORIZED, "google_identity_invalid",
                    "Google did not provide a verified identity.");
        }
        String displayName = extractGoogleDisplayName(google);
        String avatarUrl = extractGoogleAvatarUrl(google);
        User user = identities.findByProviderAndProviderSubject("GOOGLE", subject)
                .map(identity -> users.lockById(identity.getUser().getId()).orElseThrow(AuthException::unauthorized))
                .orElse(null);
        if (user == null) {
            email = email.toLowerCase(Locale.ROOT);
            if (users.existsByEmailIgnoreCase(email)) {
                throw new AuthException(HttpStatus.CONFLICT, "account_link_required",
                        "This email already has an account. Sign in using its existing method.");
            }
            user = new User("google_" + UUID.randomUUID().toString().replace("-", ""), email, null);
            user.updateGoogleProfile(displayName, avatarUrl);
            user = users.saveAndFlush(user);
            identities.saveAndFlush(new OAuthIdentity(user, subject));
        } else {
            user.updateGoogleProfile(displayName, avatarUrl);
        }
        if (!user.isEnabled()) throw AuthException.unauthorized();
        return sessions.create(user, AuthenticationType.OAUTH2);
    }

    @Transactional(readOnly = true)
    public UserResponse me(AuthPrincipal principal) {
        return UserResponse.from(currentUser(principal), principal.authenticationType());
    }

    @Transactional(readOnly = true)
    public AccountResponse account(AuthPrincipal principal) {
        User user = currentUser(principal);
        return new AccountResponse(user.getUsername(), user.getDisplayName(), user.getAvatarUrl(),
                "ROLE_" + user.getRole().name(), "{}", false,
                identities.existsByUserIdAndProvider(user.getId(), "GOOGLE"), false, false, false);
    }

    @Transactional
    public void changePassword(AuthPrincipal principal, String currentPassword, String newPassword) {
        User user = lockedUser(principal);
        verifyCurrentPassword(user, currentPassword);
        validateNewPassword(newPassword);
        user.changePassword(passwords.encode(newPassword));
        sessions.revokeAllForUser(user.getId());
    }

    @Transactional
    public void changeUsername(AuthPrincipal principal, String currentPassword, String newUsername) {
        User user = lockedUser(principal);
        verifyCurrentPassword(user, currentPassword);
        if (newUsername == null || !newUsername.matches("[A-Za-z0-9][A-Za-z0-9_.-]{2,63}")) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "invalid_username", "Username must be 3-64 letters, digits, dots, underscores or hyphens.");
        }
        if (!user.getUsername().equalsIgnoreCase(newUsername) && users.existsByUsernameIgnoreCase(newUsername)) {
            throw new AuthException(HttpStatus.CONFLICT, "account_exists", "Username is already registered.");
        }
        user.changeUsername(newUsername);
    }

    private User currentUser(AuthPrincipal principal) {
        if (principal == null) throw AuthException.unauthorized();
        User user = users.findById(principal.userId()).orElseThrow(AuthException::unauthorized);
        if (!user.isEnabled()) throw AuthException.unauthorized();
        return user;
    }

    private User lockedUser(AuthPrincipal principal) {
        if (principal == null) throw AuthException.unauthorized();
        User user = users.lockById(principal.userId()).orElseThrow(AuthException::unauthorized);
        if (!user.isEnabled()) throw AuthException.unauthorized();
        return user;
    }

    private void verifyCurrentPassword(User user, String password) {
        if (password == null || password.getBytes(StandardCharsets.UTF_8).length > 72
                || user.getPasswordHash() == null || !passwords.matches(password, user.getPasswordHash())) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "invalid_current_password", "Current password is incorrect.");
        }
    }

    private static void validateNewPassword(String password) {
        if (password == null || password.length() < 8 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "invalid_password", "Password must have at least 8 characters and at most 72 UTF-8 bytes.");
        }
    }

    private static String extractGoogleDisplayName(OidcUser google) {
        String fullName = google.getFullName();
        if ((fullName == null || fullName.isBlank()) && google.getUserInfo() != null) {
            fullName = google.getUserInfo().getFullName();
        }
        if (fullName == null || fullName.isBlank()) {
            String given = google.getGivenName();
            String family = google.getFamilyName();
            if ((given == null || given.isBlank()) && google.getUserInfo() != null) {
                given = google.getUserInfo().getGivenName();
            }
            if ((family == null || family.isBlank()) && google.getUserInfo() != null) {
                family = google.getUserInfo().getFamilyName();
            }
            String combined = ((given != null ? given.trim() : "") + " " + (family != null ? family.trim() : "")).trim();
            fullName = combined;
        }
        if (fullName == null || fullName.isBlank()) {
            return null;
        }
        String trimmed = fullName.trim();
        return trimmed.length() > 120 ? trimmed.substring(0, 120) : trimmed;
    }

    private static String extractGoogleAvatarUrl(OidcUser google) {
        String picture = google.getPicture();
        if ((picture == null || picture.isBlank()) && google.getUserInfo() != null) {
            picture = google.getUserInfo().getPicture();
        }
        if (picture == null || picture.isBlank()) {
            return null;
        }
        String trimmed = picture.trim();
        if (trimmed.length() > 512) {
            return null;
        }
        try {
            URI uri = URI.create(trimmed);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) {
                return null;
            }
            return trimmed;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
