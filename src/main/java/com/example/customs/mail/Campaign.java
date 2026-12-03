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
 * 群发任务。状态机：DRAFT -> RUNNING -> (PAUSED) -> FINISHED / CANCELED。
 * ratePerMinute / dailyLimit 是任务级发送窗口，实际发送还要过服务商策略和全局抑制名单。
 */
@Entity
@Table(name = "campaign", indexes = {
        @Index(name = "idx_campaign_status", columnList = "status"),
        @Index(name = "idx_campaign_created", columnList = "created_at")
})
@Getter
@Setter
@NoArgsConstructor
public class Campaign {

    public static final String DRAFT = "DRAFT";
    public static final String RUNNING = "RUNNING";
    public static final String PAUSED = "PAUSED";
    public static final String FINISHED = "FINISHED";
    public static final String CANCELED = "CANCELED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 200, nullable = false)
    private String name;

    @Column(name = "template_id")
    private Long templateId;

    @Column(length = 20)
    private String status = DRAFT;

    /** 每分钟最多发几封，避免触发服务商限流 */
    @Column(name = "rate_per_minute")
    private Integer ratePerMinute = 20;

    /** 单任务每日上限 */
    @Column(name = "daily_limit")
    private Integer dailyLimit = 200;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_by_name", length = 50)
    private String createdByName;

    @Column(name = "total_targets")
    private Integer totalTargets = 0;

    @Column(name = "sent_count")
    private Integer sentCount = 0;

    @Column(name = "failed_count")
    private Integer failedCount = 0;

    private LocalDateTime createdAt;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
}
