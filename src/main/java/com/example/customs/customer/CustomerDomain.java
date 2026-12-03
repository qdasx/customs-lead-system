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

/**
 * 公司域名。一个公司可以有多个域名（品牌站、分站），
 * 但一个域名只能属于一个客户——这是比"公司名唯一"可靠得多的去重依据。
 */
@Entity
@Table(name = "customer_domain", indexes = {
        @Index(name = "uk_domain", columnList = "domain", unique = true),
        @Index(name = "idx_domain_customer", columnList = "customer_id")
})
@Getter
@Setter
@NoArgsConstructor
public class CustomerDomain {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(length = 200, nullable = false)
    private String domain;

    @Column(name = "is_primary")
    private boolean primary = false;

    /** 是否人工确认过（自动从邮箱后缀推出来的域名默认未确认） */
    private boolean verified = false;

    private LocalDateTime createdAt;

    public CustomerDomain(Long customerId, String domain, boolean primary, boolean verified) {
        this.customerId = customerId;
        this.domain = domain;
        this.primary = primary;
        this.verified = verified;
        this.createdAt = LocalDateTime.now();
    }
}
