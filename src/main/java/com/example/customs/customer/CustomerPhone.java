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

/** 公司电话：一个客户可以有总机、采购、老板多个号码 */
@Entity
@Table(name = "customer_phone", indexes = {
        @Index(name = "idx_phone_customer", columnList = "customer_id")
})
@Getter
@Setter
@NoArgsConstructor
public class CustomerPhone {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(length = 50)
    private String phone;

    @Column(length = 50)
    private String label;

    private LocalDateTime createdAt;

    public CustomerPhone(Long customerId, String phone, String label) {
        this.customerId = customerId;
        this.phone = phone;
        this.label = label;
        this.createdAt = LocalDateTime.now();
    }
}
