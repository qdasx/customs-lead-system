package com.example.customs.security;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 登录会话：支持"登录设备与会话管理"。
 * token 用 32 位随机串，落库才能被管理员强制下线。
 */
@Entity
@Table(name = "auth_session", indexes = {
        @Index(name = "idx_session_user", columnList = "user_id"),
        @Index(name = "idx_session_expire", columnList = "expires_at")
})
@Getter
@Setter
@NoArgsConstructor
public class AuthSession {

    @Id
    @Column(length = 64)
    private String token;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(length = 50)
    private String username;

    @Column(length = 50)
    private String ip;

    @Column(name = "user_agent", length = 300)
    private String userAgent;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    private boolean revoked = false;
}
