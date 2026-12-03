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

/** 客户标签：行业、规模、意向产品等，用于筛选和分群群发 */
@Entity
@Table(name = "customer_tag", indexes = {
        @Index(name = "uk_customer_tag", columnList = "customer_id,tag", unique = true),
        @Index(name = "idx_tag", columnList = "tag")
})
@Getter
@Setter
@NoArgsConstructor
public class CustomerTag {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(length = 50, nullable = false)
    private String tag;

    private LocalDateTime createdAt;

    public CustomerTag(Long customerId, String tag) {
        this.customerId = customerId;
        this.tag = tag;
        this.createdAt = LocalDateTime.now();
    }
}
