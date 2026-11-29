package com.hoamzdev.pdf_tools.auth.repository;

import java.util.Optional;

import com.hoamzdev.pdf_tools.auth.entity.RefreshToken;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {
    @Query("select t.session.id from RefreshToken t where t.tokenHash = :hash")
    Optional<String> findSessionIdByHash(@Param("hash") String hash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from RefreshToken t where t.tokenHash = :hash")
    Optional<RefreshToken> lockByHash(@Param("hash") String hash);

    @Modifying
    @Query("update RefreshToken t set t.revoked = true where t.session.id = :sessionId")
    void revokeSessionTokens(@Param("sessionId") String sessionId);

    @Modifying
    @Query("update RefreshToken t set t.revoked = true where t.user.id = :userId")
    void revokeAllForUser(@Param("userId") Long userId);
}
