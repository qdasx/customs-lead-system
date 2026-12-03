package com.example.customs.security;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** 账号：统一账号体系的唯一入口，团队协作中心和组织权限都挂在它上面。 */
@Entity
@Table(name = "sys_user", indexes = {
        @Index(name = "uk_user_username", columnList = "username", unique = true)
})
@Getter
@Setter
@NoArgsConstructor
public class SysUser {

    public static final String ACTIVE = "ACTIVE";
    public static final String DISABLED = "DISABLED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 50, nullable = false)
    private String username;

    @Column(name = "password_hash", length = 200, nullable = false)
    private String passwordHash;

    @Column(name = "display_name", length = 50)
    private String displayName;

    @Column(length = 100)
    private String email;

    @Column(length = 20)
    private String phone;

    /** 所属组织/部门，团队协作中心按这个分组 */
    @Column(length = 50)
    private String department;

    @Column(length = 20)
    private String status = ACTIVE;

    /** 初始密码或管理员重置后强制改密 */
    @Column(name = "must_change_password")
    private boolean mustChangePassword = false;

    private LocalDateTime createdAt;
    private LocalDateTime lastLoginAt;
}
