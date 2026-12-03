package com.example.customs.mail;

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
 * 单封邮件。唯一约束 (campaign_id, contact_id) 就是"消息唯一 ID"：
 * 重复投递只会命中同一行，不会真的发两封。
 *
 * 状态机：PENDING -> SENDING -> SENT
 *                    ↘ RETRYING -> SENDING ...
 *                    ↘ FAILED（本次失败可重试）
 *                    ↘ DEAD（超过最大重试，进死信）
 *        任意阶段命中抑制名单 -> SUPPRESSED
 *        服务商回执退信 -> BOUNCED
 */
@Entity
@Table(name = "email_message", indexes = {
        @Index(name = "uk_message_campaign_contact", columnList = "campaign_id,contact_id", unique = true),
        @Index(name = "idx_message_status", columnList = "status"),
        @Index(name = "idx_message_email", columnList = "email")
})
@Getter
@Setter
@NoArgsConstructor
public class EmailMessage {

    public static final String PENDING = "PENDING";
    public static final String QUEUED = "QUEUED";
    public static final String SENDING = "SENDING";
    public static final String SENT = "SENT";
    public static final String FAILED = "FAILED";
    public static final String RETRYING = "RETRYING";
    public static final String BOUNCED = "BOUNCED";
    public static final String SUPPRESSED = "SUPPRESSED";
    public static final String DEAD = "DEAD";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "campaign_id", nullable = false)
    private Long campaignId;

    @Column(name = "contact_id")
    private Long contactId;

    @Column(length = 200, nullable = false)
    private String email;

    @Column(length = 300)
    private String subject;

    @Column(length = 20)
    private String status = PENDING;

    @Column(name = "retry_count")
    private int retryCount = 0;

    @Column(name = "max_retry")
    private int maxRetry = 3;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "provider_message_id", length = 200)
    private String providerMessageId;

    @Column(name = "last_attempt_at")
    private LocalDateTime lastAttemptAt;

    private LocalDateTime sentAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
