package com.example.customs;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 线索：把"查到的公司"沉淀成"要跟的客户"。
 * 没有这张表，系统只是查询工具；有了它，才有"拓客—跟进—成单"的业务闭环。
 */
@Entity
@Table(name = "leads", indexes = {
        @Index(name = "uk_lead_company", columnList = "company_key", unique = true),
        @Index(name = "idx_lead_status", columnList = "status"),
        @Index(name = "idx_lead_updated", columnList = "updated_at")
})
public class Lead {

    /** 线索状态：新发现 / 已联系 / 已回复 / 已关闭 */
    public static final String NEW = "NEW";
    public static final String CONTACTED = "CONTACTED";
    public static final String REPLIED = "REPLIED";
    public static final String CLOSED = "CLOSED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_key", length = 200)
    private String companyKey;

    @Column(name = "company_name")
    private String companyName;

    @Column(name = "country_code", length = 10)
    private String countryCode;

    @Column(length = 20)
    private String status;

    @Column(length = 500)
    private String note;

    @Column(length = 50)
    private String owner;

    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = createdAt;
        if (status == null || status.isBlank()) status = NEW;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public static boolean validStatus(String s) {
        return NEW.equals(s) || CONTACTED.equals(s) || REPLIED.equals(s) || CLOSED.equals(s);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getCompanyKey() { return companyKey; }
    public void setCompanyKey(String companyKey) { this.companyKey = companyKey; }
    public String getCompanyName() { return companyName; }
    public void setCompanyName(String companyName) { this.companyName = companyName; }
    public String getCountryCode() { return countryCode; }
    public void setCountryCode(String countryCode) { this.countryCode = countryCode; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
    public String getOwner() { return owner; }
    public void setOwner(String owner) { this.owner = owner; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
