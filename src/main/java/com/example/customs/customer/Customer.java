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
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 客户公司（customer）。规则：
 *  - 公司名不唯一：一家公司可能有多个品牌名，名称只做检索和相似度提示；
 *  - 域名、邮箱各自的唯一性在子表上约束；
 *  - 删除是软删除，email/域名会带 "#deleted-<id>" 后缀释放唯一槽位。
 */
@Entity
@Table(name = "customer", indexes = {
        @Index(name = "idx_customer_name", columnList = "name"),
        @Index(name = "idx_customer_norm", columnList = "normalized_name"),
        @Index(name = "idx_customer_owner", columnList = "owner_id"),
        @Index(name = "idx_customer_country", columnList = "country")
})
@Getter
@Setter
@NoArgsConstructor
public class Customer {

    public static final String ACTIVE = "ACTIVE";
    public static final String MERGED = "MERGED";
    public static final String DELETED = "DELETED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 200, nullable = false)
    private String name;

    /** 去空格、去符号、转小写后的名字，用于相似度比较 */
    @Column(name = "normalized_name", length = 200)
    private String normalizedName;

    @Column(length = 50)
    private String country;

    @Column(length = 200)
    private String website;

    @Column(length = 50)
    private String industry;

    /** 客户归属业务员，数据权限按这个字段过滤 */
    @Column(name = "owner_id")
    private Long ownerId;

    @Column(name = "owner_name", length = 50)
    private String ownerName;

    @Column(length = 20)
    private String status = ACTIVE;

    /** 来源：TRADE=海关数据线索，IMPORT=表格导入，MANUAL=手工新建 */
    @Column(length = 20)
    private String source;

    /** 关联的海关数据公司 key，方便回看提单 */
    @Column(name = "trade_company_key", length = 200)
    private String tradeCompanyKey;

    @Column(length = 1000)
    private String remark;

    private boolean deleted = false;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @Column(name = "created_by")
    private Long createdBy;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    @Version
    private Long version;

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = createdAt;
        if (status == null) status = ACTIVE;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
