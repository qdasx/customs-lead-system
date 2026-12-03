package com.example.customs.audit;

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

/**
 * 操作日志：只记写操作（新增/修改/删除/发送/授权），不记查询。
 * 规范里"所有关键业务操作必须有操作日志"——查询也记会把表撑爆，且没有审计价值。
 */
@Entity
@Table(name = "audit_log", indexes = {
        @Index(name = "idx_audit_user", columnList = "user_id"),
        @Index(name = "idx_audit_target", columnList = "target_type,target_id"),
        @Index(name = "idx_audit_time", columnList = "created_at")
})
@Getter
@Setter
@NoArgsConstructor
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id")
    private Long userId;

    @Column(length = 50)
    private String username;

    @Column(length = 100, nullable = false)
    private String action;

    @Column(name = "target_type", length = 50)
    private String targetType;

    @Column(name = "target_id", length = 100)
    private String targetId;

    /** 入参摘要（已脱敏、截断），用于回溯"当时改了什么" */
    @Column(length = 2000)
    private String detail;

    @Column(length = 50)
    private String ip;

    /** OK / FAIL */
    @Column(length = 10)
    private String result;

    @Column(length = 300)
    private String error;

    @Column(name = "created_at")
    private LocalDateTime createdAt;
}
