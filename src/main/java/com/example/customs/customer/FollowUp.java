package com.example.customs.customer;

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

/** 跟进记录：谁、什么时候、用什么方式、聊了什么、下次什么时候跟 */
@Entity
@Table(name = "follow_up", indexes = {
        @Index(name = "idx_followup_customer", columnList = "customer_id"),
        @Index(name = "idx_followup_user", columnList = "user_id"),
        @Index(name = "idx_followup_next", columnList = "next_follow_at")
})
@Getter
@Setter
@NoArgsConstructor
public class FollowUp {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "contact_id")
    private Long contactId;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "username", length = 50)
    private String username;

    /** CALL / EMAIL / WECHAT / MEETING / OTHER */
    @Column(length = 20)
    private String type;

    @Column(length = 2000)
    private String content;

    @Column(name = "next_follow_at")
    private LocalDateTime nextFollowAt;

    private LocalDateTime createdAt;

    public FollowUp(Long customerId, Long contactId, Long userId, String username,
                    String type, String content, LocalDateTime nextFollowAt) {
        this.customerId = customerId;
        this.contactId = contactId;
        this.userId = userId;
        this.username = username;
        this.type = type;
        this.content = content;
        this.nextFollowAt = nextFollowAt;
        this.createdAt = LocalDateTime.now();
    }
}
