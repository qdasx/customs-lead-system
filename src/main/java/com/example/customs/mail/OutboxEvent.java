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
 * 事务性发件箱（Outbox）。
 * 业务事务里只写这张表，由中继线程负责投递到 MQ 或直接处理——
 * 解决"数据库提交成功但消息没发出去"的经典问题，且不依赖 MQ 一定可用。
 */
@Entity
@Table(name = "outbox_event", indexes = {
        @Index(name = "idx_outbox_status", columnList = "status,id")
})
@Getter
@Setter
@NoArgsConstructor
public class OutboxEvent {

    public static final String NEW = "NEW";
    public static final String SENT = "SENT";
    public static final String FAILED = "FAILED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_type", length = 50, nullable = false)
    private String eventType;

    @Column(length = 2000)
    private String payload;

    @Column(length = 20)
    private String status = NEW;

    private int attempts = 0;

    @Column(name = "last_error", length = 300)
    private String lastError;

    private LocalDateTime createdAt;
    private LocalDateTime publishedAt;

    public OutboxEvent(String eventType, String payload) {
        this.eventType = eventType;
        this.payload = payload;
        this.createdAt = LocalDateTime.now();
    }
}
