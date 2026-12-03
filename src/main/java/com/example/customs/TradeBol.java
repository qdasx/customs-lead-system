package com.example.customs;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 本地海关数据资产：提单（Bill of Lading）。
 *
 * 索引说明：hs_codes / products 是多值长文本（varchar 2000/4000），
 * MySQL utf8mb4 下建全文索引会超键长，所以只给"精确查询用"的列建索引，
 * HS 检索走 company 表的 primary_hs 前缀匹配。
 */
@Entity
@Table(name = "trade_bols", indexes = {
        @Index(name = "uk_bol_number", columnList = "bol_number", unique = true),
        @Index(name = "idx_bol_company_name", columnList = "company_name"),
        @Index(name = "idx_bol_company_key", columnList = "company_key"),
        @Index(name = "idx_bol_supplier_name", columnList = "supplier_name"),
        @Index(name = "idx_bol_arrival", columnList = "arrival_date")
})
public class TradeBol {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "bol_number", length = 100)
    private String bolNumber;

    @Column(name = "bol_type", length = 20)
    private String bolType;

    @Column(name = "master_bol_number", length = 100)
    private String masterBolNumber;

    @Column(name = "arrival_date", length = 20)
    private String arrivalDate;

    @Column(name = "company_name")
    private String companyName;

    @Column(name = "company_key", length = 200)
    private String companyKey;

    @Column(name = "company_country_code", length = 10)
    private String companyCountryCode;

    @Column(name = "supplier_name")
    private String supplierName;

    @Column(name = "supplier_key", length = 200)
    private String supplierKey;

    @Column(name = "supplier_country_code", length = 10)
    private String supplierCountryCode;

    @Column(name = "entry_port", length = 100)
    private String entryPort;

    @Column(name = "exit_port", length = 100)
    private String exitPort;

    @Column(name = "hs_codes", length = 2000)
    private String hsCodes;

    @Column(name = "products", length = 4000)
    private String products;

    private String weight;
    private String teu;

    @Column(name = "containers", length = 8000)
    private String containers;

    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getBolNumber() { return bolNumber; }
    public void setBolNumber(String bolNumber) { this.bolNumber = bolNumber; }
    public String getBolType() { return bolType; }
    public void setBolType(String bolType) { this.bolType = bolType; }
    public String getMasterBolNumber() { return masterBolNumber; }
    public void setMasterBolNumber(String masterBolNumber) { this.masterBolNumber = masterBolNumber; }
    public String getArrivalDate() { return arrivalDate; }
    public void setArrivalDate(String arrivalDate) { this.arrivalDate = arrivalDate; }
    public String getCompanyName() { return companyName; }
    public void setCompanyName(String companyName) { this.companyName = companyName; }
    public String getCompanyKey() { return companyKey; }
    public void setCompanyKey(String companyKey) { this.companyKey = companyKey; }
    public String getCompanyCountryCode() { return companyCountryCode; }
    public void setCompanyCountryCode(String companyCountryCode) { this.companyCountryCode = companyCountryCode; }
    public String getSupplierName() { return supplierName; }
    public void setSupplierName(String supplierName) { this.supplierName = supplierName; }
    public String getSupplierKey() { return supplierKey; }
    public void setSupplierKey(String supplierKey) { this.supplierKey = supplierKey; }
    public String getSupplierCountryCode() { return supplierCountryCode; }
    public void setSupplierCountryCode(String supplierCountryCode) { this.supplierCountryCode = supplierCountryCode; }
    public String getEntryPort() { return entryPort; }
    public void setEntryPort(String entryPort) { this.entryPort = entryPort; }
    public String getExitPort() { return exitPort; }
    public void setExitPort(String exitPort) { this.exitPort = exitPort; }
    public String getHsCodes() { return hsCodes; }
    public void setHsCodes(String hsCodes) { this.hsCodes = hsCodes; }
    public String getProducts() { return products; }
    public void setProducts(String products) { this.products = products; }
    public String getWeight() { return weight; }
    public void setWeight(String weight) { this.weight = weight; }
    public String getTeu() { return teu; }
    public void setTeu(String teu) { this.teu = teu; }
    public String getContainers() { return containers; }
    public void setContainers(String containers) { this.containers = containers; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
