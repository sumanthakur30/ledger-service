package com.shopmanagement.ledgerservice.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

@Entity
@Table(name = "shop_fiscal_years")
public class ShopFiscalYear {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "shop_id", nullable = false, length = 64)
    private String shopId;

    @Column(nullable = false, length = 20)
    private String code;

    @Column(nullable = false, length = 80)
    private String name;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(nullable = false, length = 20)
    private String status = "OPEN";

    @Column(name = "opening_transferred", nullable = false)
    private Boolean openingTransferred = Boolean.FALSE;

    @Column(name = "close_voucher_id")
    private Long closeVoucherId;

    /** Go-live / opening OB voucher (source OPENING_BALANCE), distinct from year-end close. */
    @Column(name = "opening_voucher_id")
    private Long openingVoucherId;

    @Column(name = "opening_total_debit", precision = 14, scale = 2)
    private BigDecimal openingTotalDebit;

    @Column(name = "opening_total_credit", precision = 14, scale = 2)
    private BigDecimal openingTotalCredit;

    @Column(name = "opening_posted_at")
    private LocalDateTime openingPostedAt;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    @Column(name = "closed_by", length = 120)
    private String closedBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public String getShopId() { return shopId; }
    public void setShopId(String shopId) { this.shopId = shopId; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Boolean getOpeningTransferred() { return openingTransferred; }
    public void setOpeningTransferred(Boolean openingTransferred) { this.openingTransferred = openingTransferred; }
    public Long getCloseVoucherId() { return closeVoucherId; }
    public void setCloseVoucherId(Long closeVoucherId) { this.closeVoucherId = closeVoucherId; }
    public Long getOpeningVoucherId() { return openingVoucherId; }
    public void setOpeningVoucherId(Long openingVoucherId) { this.openingVoucherId = openingVoucherId; }
    public BigDecimal getOpeningTotalDebit() { return openingTotalDebit; }
    public void setOpeningTotalDebit(BigDecimal openingTotalDebit) { this.openingTotalDebit = openingTotalDebit; }
    public BigDecimal getOpeningTotalCredit() { return openingTotalCredit; }
    public void setOpeningTotalCredit(BigDecimal openingTotalCredit) { this.openingTotalCredit = openingTotalCredit; }
    public LocalDateTime getOpeningPostedAt() { return openingPostedAt; }
    public void setOpeningPostedAt(LocalDateTime openingPostedAt) { this.openingPostedAt = openingPostedAt; }
    public LocalDateTime getClosedAt() { return closedAt; }
    public void setClosedAt(LocalDateTime closedAt) { this.closedAt = closedAt; }
    public String getClosedBy() { return closedBy; }
    public void setClosedBy(String closedBy) { this.closedBy = closedBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public boolean isClosed() {
        return "CLOSED".equalsIgnoreCase(status);
    }
}
