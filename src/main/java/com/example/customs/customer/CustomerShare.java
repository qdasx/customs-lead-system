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

/** 团队协作：把客户共享给同事，READ 只能看，WRITE 可以跟进和维护 */
@Entity
@Table(name = "customer_share", indexes = {
        @Index(name = "uk_share", columnList = "customer_id,user_id", unique = true),
        @Index(name = "idx_share_user", columnList = "user_id")
})
@Getter
@Setter
@NoArgsConstructor
public class CustomerShare {

    public static final String READ = "READ";
    public static final String WRITE = "WRITE";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(length = 10)
    private String permission = READ;

    @Column(length = 50)
    private String grantedBy;

    private LocalDateTime createdAt;

    public CustomerShare(Long customerId, Long userId, String permission, String grantedBy) {
        this.customerId = customerId;
        this.userId = userId;
        this.permission = permission;
        this.grantedBy = grantedBy;
        this.createdAt = LocalDateTime.now();
    }
}
