package com.hoamzdev.pdf_tools.auth.repository;

import java.util.Optional;

import com.hoamzdev.pdf_tools.auth.entity.AuthSession;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuthSessionRepository extends JpaRepository<AuthSession, String> {
    @EntityGraph(attributePaths = "user")
    Optional<AuthSession> findWithUserById(String id);

    @Query("select s.user.id from AuthSession s where s.id = :id")
    Optional<Long> findUserId(@Param("id") String id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from AuthSession s where s.id = :id")
    Optional<AuthSession> lockById(@Param("id") String id);

    @Modifying
    @Query("update AuthSession s set s.revoked = true where s.user.id = :userId")
    void revokeAllForUser(@Param("userId") Long userId);
}
