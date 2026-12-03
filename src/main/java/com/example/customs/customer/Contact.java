package com.example.customs.customer;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 联系人。邮箱是全库唯一的业务标识：
 *  - 落库前统一 trim + 小写；
 *  - 软删除时把邮箱改成 email#deleted-<id>，把唯一槽位让出来；
 *  - 同一邮箱不允许挂两个联系人，发现重复走合并流程。
 */
@Entity
@Table(name = "contact", indexes = {
        @Index(name = "uk_contact_email", columnList = "email_normalized", unique = true),
        @Index(name = "idx_contact_customer", columnList = "customer_id")
})
@Getter
@Setter
@NoArgsConstructor
public class Contact {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(length = 100)
    private String name;

    @Column(length = 100)
    private String title;

    @Column(length = 200)
    private String email;

    @Column(name = "email_normalized", length = 200)
    private String emailNormalized;

    @Column(length = 50)
    private String phone;

    @Column(length = 50)
    private String wechat;

    @Column(name = "is_primary")
    private boolean primary = false;

    /** 退订/退信后置为 false，发送前统一校验 */
    @Column(name = "subscribed")
    private boolean subscribed = true;

    private boolean deleted = false;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = createdAt;
        if (email != null) {
            emailNormalized = email.trim().toLowerCase();
            email = emailNormalized;
        }
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
        if (email != null) {
            emailNormalized = email.trim().toLowerCase();
            email = emailNormalized;
        }
    }
}
