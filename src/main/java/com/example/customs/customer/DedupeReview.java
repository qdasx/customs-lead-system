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
 * 疑似重复客户审核队列。
 * 规范要求"不能仅凭公司名称直接删除疑似重复客户"——所以相似度只产生待审任务，
 * 由人工决定合并还是忽略，合并动作另记 customer_merge_log。
 */
@Entity
@Table(name = "dedupe_review", indexes = {
        @Index(name = "idx_dedupe_status", columnList = "status"),
        @Index(name = "idx_dedupe_pair", columnList = "customer_a,customer_b")
})
@Getter
@Setter
@NoArgsConstructor
public class DedupeReview {

    public static final String PENDING = "PENDING";
    public static final String MERGED = "MERGED";
    public static final String IGNORED = "IGNORED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "customer_a", nullable = false)
    private Long customerA;

    @Column(name = "customer_b", nullable = false)
    private Long customerB;

    /** 0~1 的相似度，仅作参考，不作为自动合并依据 */
    private double similarity;

    @Column(length = 200)
    private String reason;

    @Column(length = 20)
    private String status = PENDING;

    @Column(length = 50)
    private String operator;

    private LocalDateTime createdAt;
    private LocalDateTime handledAt;

    public DedupeReview(Long customerA, Long customerB, double similarity, String reason) {
        this.customerA = customerA;
        this.customerB = customerB;
        this.similarity = similarity;
        this.reason = reason;
        this.createdAt = LocalDateTime.now();
    }
}
