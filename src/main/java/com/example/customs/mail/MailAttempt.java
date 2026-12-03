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

/** 每次发送尝试的明细：排查"为什么没发出去"时只看这张表 */
@Entity
@Table(name = "mail_attempt", indexes = {
        @Index(name = "idx_attempt_message", columnList = "message_id")
})
@Getter
@Setter
@NoArgsConstructor
public class MailAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "message_id", nullable = false)
    private Long messageId;

    @Column(name = "attempt_no")
    private int attemptNo;

    /** OK / SMTP_ERROR / RATE_LIMITED / SUPPRESSED */
    @Column(length = 20)
    private String result;

    @Column(name = "error_code", length = 50)
    private String errorCode;

    @Column(length = 500)
    private String detail;

    private LocalDateTime createdAt;

    public MailAttempt(Long messageId, int attemptNo, String result, String errorCode, String detail) {
        this.messageId = messageId;
        this.attemptNo = attemptNo;
        this.result = result;
        this.errorCode = errorCode;
        this.detail = detail;
        this.createdAt = LocalDateTime.now();
    }
}
