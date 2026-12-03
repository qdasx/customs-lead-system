package com.example.customs.mail;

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
 * 发送目标快照。任务一旦启动，名单就固定下来：
 * 之后客户改名、联系人删除、名单调整，都不会影响这次任务的可追溯性。
 */
@Entity
@Table(name = "campaign_target", indexes = {
        @Index(name = "uk_campaign_contact", columnList = "campaign_id,contact_id", unique = true),
        @Index(name = "idx_target_campaign", columnList = "campaign_id")
})
@Getter
@Setter
@NoArgsConstructor
public class CampaignTarget {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "campaign_id", nullable = false)
    private Long campaignId;

    @Column(name = "contact_id")
    private Long contactId;

    @Column(name = "customer_id")
    private Long customerId;

    /** 快照：发信时即使联系人被改，这里仍是当时的地址和称呼 */
    @Column(length = 200, nullable = false)
    private String email;

    @Column(name = "contact_name", length = 100)
    private String contactName;

    @Column(name = "company_name", length = 200)
    private String companyName;

    private LocalDateTime createdAt;

    public CampaignTarget(Long campaignId, Long contactId, Long customerId, String email,
                          String contactName, String companyName) {
        this.campaignId = campaignId;
        this.contactId = contactId;
        this.customerId = customerId;
        this.email = email;
        this.contactName = contactName;
        this.companyName = companyName;
        this.createdAt = LocalDateTime.now();
    }
}
