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
 * 本地海关数据资产：公司画像（进口商/供应商）。
 * 由外部数据源播种（Kirchner 公开源 / ImportYeti 官方 API）后落库，本库即"自己的 importyeti"。
 *
 * 索引说明：
 *  - key_name 唯一索引，播种按 key 幂等更新；
 *  - name 普通索引，支撑公司名模糊查询（MySQL 下 like '%x%' 用不上索引，但精确/前缀查询能用）；
 *  - primary_hs 前缀索引用字段，HS 检索走 StartingWith，能命中 B+Tree 索引。
 */
@Entity
@Table(name = "trade_companies", indexes = {
        @Index(name = "uk_company_key", columnList = "key_name", unique = true),
        @Index(name = "idx_company_name", columnList = "name"),
        @Index(name = "idx_company_primary_hs", columnList = "primary_hs"),
        @Index(name = "idx_company_updated", columnList = "updated_at")
})
public class TradeCompany {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 唯一键，形如 company/walmart、supplier/damco-india */
    @Column(name = "key_name", length = 200)
    private String key;

    /** company 进口商 / supplier 供应商 */
    private String type;

    private String name;
    private String country;

    @Column(name = "country_code", length = 10)
    private String countryCode;

    private String address;
    private String website;
    private String phone;
    private String email;

    /** 主 HS 编码（取 hsCodes 里第一个），用于前缀检索和索引 */
    @Column(name = "primary_hs", length = 12)
    private String primaryHs;

    @Column(name = "hs_codes", length = 2000)
    private String hsCodes;

    @Column(name = "total_shipments")
    private Long totalShipments;

    @Column(name = "most_recent_shipment")
    private String mostRecentShipment;

    @Column(name = "companies", length = 2000)
    private String companies;

    @Column(length = 10000)
    private String detail;

    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getKey() { return key; }
    public void setKey(String key) { this.key = key; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getCountry() { return country; }
    public void setCountry(String country) { this.country = country; }
    public String getCountryCode() { return countryCode; }
    public void setCountryCode(String countryCode) { this.countryCode = countryCode; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getWebsite() { return website; }
    public void setWebsite(String website) { this.website = website; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPrimaryHs() { return primaryHs; }
    public void setPrimaryHs(String primaryHs) { this.primaryHs = primaryHs; }
    public String getHsCodes() { return hsCodes; }
    public void setHsCodes(String hsCodes) { this.hsCodes = hsCodes; }
    public Long getTotalShipments() { return totalShipments; }
    public void setTotalShipments(Long totalShipments) { this.totalShipments = totalShipments; }
    public String getMostRecentShipment() { return mostRecentShipment; }
    public void setMostRecentShipment(String mostRecentShipment) { this.mostRecentShipment = mostRecentShipment; }
    public String getCompanies() { return companies; }
    public void setCompanies(String companies) { this.companies = companies; }
    public String getDetail() { return detail; }
    public void setDetail(String detail) { this.detail = detail; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
