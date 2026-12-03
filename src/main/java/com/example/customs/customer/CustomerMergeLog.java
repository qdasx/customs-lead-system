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

/** 合并留痕：保留原始 ID 映射，保证合并后还能追溯"这条联系人原来在哪家公司" */
@Entity
@Table(name = "customer_merge_log", indexes = {
        @Index(name = "idx_merge_source", columnList = "source_id"),
        @Index(name = "idx_merge_target", columnList = "target_id")
})
@Getter
@Setter
@NoArgsConstructor
public class CustomerMergeLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "source_id", nullable = false)
    private Long sourceId;

    @Column(name = "source_name", length = 200)
    private String sourceName;

    @Column(name = "target_id", nullable = false)
    private Long targetId;

    @Column(name = "target_name", length = 200)
    private String targetName;

    /** 搬过去的联系人/域名/跟进条数，JSON 存 */
    @Column(length = 1000)
    private String detail;

    @Column(length = 50)
    private String operator;

    private LocalDateTime createdAt;

    public CustomerMergeLog(Long sourceId, String sourceName, Long targetId, String targetName,
                            String detail, String operator) {
        this.sourceId = sourceId;
        this.sourceName = sourceName;
        this.targetId = targetId;
        this.targetName = targetName;
        this.detail = detail;
        this.operator = operator;
        this.createdAt = LocalDateTime.now();
    }
}
