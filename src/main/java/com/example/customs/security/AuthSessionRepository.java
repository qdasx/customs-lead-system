package com.example.customs.security;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface AuthSessionRepository extends JpaRepository<AuthSession, String> {

    Optional<AuthSession> findByTokenAndRevokedFalse(String token);

    List<AuthSession> findByUserIdAndRevokedFalse(Long userId);

    List<AuthSession> findByExpiresAtBefore(LocalDateTime time);
}
