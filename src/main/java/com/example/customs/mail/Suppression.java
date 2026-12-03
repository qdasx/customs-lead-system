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
 * 全局抑制名单（退订 / 退信 / 投诉 / 人工拉黑）。
 * 发送前必查：即使在任务名单里，命中这里也不发。
 * 域名级抑制用于"整家公司都别打扰"，可以由人工解除。
 */
@Entity
@Table(name = "suppression", indexes = {
        @Index(name = "uk_suppression_email", columnList = "email_normalized", unique = true),
        @Index(name = "idx_suppression_domain", columnList = "domain")
})
@Getter
@Setter
@NoArgsConstructor
public class Suppression {

    public static final String UNSUBSCRIBE = "UNSUBSCRIBE";
    public static final String BOUNCE = "BOUNCE";
    public static final String COMPLAINT = "COMPLAINT";
    public static final String MANUAL = "MANUAL";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "email_normalized", length = 200, nullable = false)
    private String emailNormalized;

    @Column(length = 200)
    private String domain;

    @Column(length = 20)
    private String reason;

    @Column(length = 200)
    private String source;

    @Column(length = 300)
    private String note;

    private LocalDateTime createdAt;

    public Suppression(String emailNormalized, String reason, String source, String note) {
        this.emailNormalized = emailNormalized;
        int at = emailNormalized == null ? -1 : emailNormalized.indexOf('@');
        this.domain = at > 0 ? emailNormalized.substring(at + 1) : null;
        this.reason = reason;
        this.source = source;
        this.note = note;
        this.createdAt = LocalDateTime.now();
    }
}
