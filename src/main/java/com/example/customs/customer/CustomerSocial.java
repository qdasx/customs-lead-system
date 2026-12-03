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

/** 社交账号：LinkedIn / Facebook / WhatsApp 等，外贸触达常用 */
@Entity
@Table(name = "customer_social", indexes = {
        @Index(name = "idx_social_customer", columnList = "customer_id")
})
@Getter
@Setter
@NoArgsConstructor
public class CustomerSocial {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(length = 30)
    private String platform;

    @Column(length = 200)
    private String account;

    private LocalDateTime createdAt;

    public CustomerSocial(Long customerId, String platform, String account) {
        this.customerId = customerId;
        this.platform = platform;
        this.account = account;
        this.createdAt = LocalDateTime.now();
    }
}
