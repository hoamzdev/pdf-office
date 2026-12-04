package com.hoamzdev.pdf_tools.auth.service;

import java.time.Instant;
import java.util.Optional;

import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.AccountResponse;
import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.AuthResponse;
import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.SessionResponse;
import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.UserResponse;
import com.hoamzdev.pdf_tools.auth.entity.AuthSession.AuthenticationType;
import com.hoamzdev.pdf_tools.auth.entity.OAuthIdentity;
import com.hoamzdev.pdf_tools.auth.entity.User;
import com.hoamzdev.pdf_tools.auth.repository.OAuthIdentityRepository;
import com.hoamzdev.pdf_tools.auth.repository.UserRepository;
import com.hoamzdev.pdf_tools.auth.security.AuthPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AuthServiceGoogleProfileTests {

    private UserRepository users;
    private OAuthIdentityRepository identities;
    private AuthSessionService sessions;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        identities = mock(OAuthIdentityRepository.class);
        sessions = mock(AuthSessionService.class);
        authService = new AuthService(users, identities, sessions, new BCryptPasswordEncoder(4), mock(EmailOtpService.class));
    }

    @Test
    void loginWithGoogleStoresAndReturnsGoogleNameAndAvatar() {
        OidcUser google = mock(OidcUser.class);
        when(google.getSubject()).thenReturn("google-sub-123");
        when(google.getEmail()).thenReturn("Hoa@Example.com");
        when(google.getEmailVerified()).thenReturn(true);
        when(google.getFullName()).thenReturn("Nguyen Van Hoa");
        when(google.getPicture()).thenReturn("https://lh3.googleusercontent.com/a/avatar123=s96-c");

        when(identities.findByProviderAndProviderSubject("GOOGLE", "google-sub-123")).thenReturn(Optional.empty());
        when(users.existsByEmailIgnoreCase("hoa@example.com")).thenReturn(false);
        when(users.saveAndFlush(any(User.class))).thenAnswer(inv -> {
            User saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 42L);
            return saved;
        });
        when(sessions.create(any(User.class), eq(AuthenticationType.OAUTH2))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            return new TokenGrant(
                    new AuthResponse(UserResponse.from(u, AuthenticationType.OAUTH2),
                            new SessionResponse("jwt", 900)),
                    "refresh", Instant.now().plusSeconds(3600));
        });

        TokenGrant grant = authService.loginWithGoogle(google);

        UserResponse user = grant.response().user();
        assertThat(user.displayName()).isEqualTo("Nguyen Van Hoa");
        assertThat(user.avatarUrl()).isEqualTo("https://lh3.googleusercontent.com/a/avatar123=s96-c");
        assertThat(user.email()).isEqualTo("hoa@example.com");
    }

    @Test
    void loginWithGoogleUpdatesExistingUserAndIgnoresNonHttpsAvatar() {
        User existing = new User("google_existing", "hoa@example.com", null);
        ReflectionTestUtils.setField(existing, "id", 7L);
        existing.updateGoogleProfile("Old Name", "https://lh3.googleusercontent.com/old");
        OAuthIdentity identity = new OAuthIdentity(existing, "google-sub-7");

        OidcUser google = mock(OidcUser.class);
        when(google.getSubject()).thenReturn("google-sub-7");
        when(google.getEmail()).thenReturn("hoa@example.com");
        when(google.getEmailVerified()).thenReturn(true);
        when(google.getFullName()).thenReturn("New Google Name");
        when(google.getPicture()).thenReturn("http://insecure.example.com/pic.png");

        when(identities.findByProviderAndProviderSubject("GOOGLE", "google-sub-7")).thenReturn(Optional.of(identity));
        when(users.lockById(7L)).thenReturn(Optional.of(existing));
        when(sessions.create(any(User.class), eq(AuthenticationType.OAUTH2))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            return new TokenGrant(
                    new AuthResponse(UserResponse.from(u, AuthenticationType.OAUTH2),
                            new SessionResponse("jwt", 900)),
                    "refresh", Instant.now().plusSeconds(3600));
        });

        TokenGrant grant = authService.loginWithGoogle(google);

        assertThat(grant.response().user().displayName()).isEqualTo("New Google Name");
        assertThat(grant.response().user().avatarUrl()).isEqualTo("https://lh3.googleusercontent.com/old");

        when(users.findById(7L)).thenReturn(Optional.of(existing));
        when(identities.existsByUserIdAndProvider(7L, "GOOGLE")).thenReturn(true);
        AuthPrincipal principal = new AuthPrincipal(7L, "sid-1", "google_existing", AuthenticationType.OAUTH2);

        UserResponse me = authService.me(principal);
        AccountResponse account = authService.account(principal);
        assertThat(me.displayName()).isEqualTo("New Google Name");
        assertThat(account.displayName()).isEqualTo("New Google Name");
        assertThat(account.avatarUrl()).isEqualTo("https://lh3.googleusercontent.com/old");
    }
}
