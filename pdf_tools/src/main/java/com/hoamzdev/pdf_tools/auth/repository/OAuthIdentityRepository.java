package com.hoamzdev.pdf_tools.auth.repository;

import java.util.Optional;

import com.hoamzdev.pdf_tools.auth.entity.OAuthIdentity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OAuthIdentityRepository extends JpaRepository<OAuthIdentity, Long> {
    Optional<OAuthIdentity> findByProviderAndProviderSubject(String provider, String subject);
    boolean existsByUserIdAndProvider(Long userId, String provider);
}
