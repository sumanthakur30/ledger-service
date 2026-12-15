package com.shopmanagement.ledgerservice.model;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

@Entity
@Table(name = "shop_accounting_settings")
@IdClass(ShopPeriodLockId.class)
public class ShopAccountingSettings {

    @Id
    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Id
    @Column(name = "shop_id", nullable = false, length = 64)
    private String shopId;

    /** WAVG (default) or FIFO — reporting/policy preference for inventory valuation. */
    @Column(name = "inventory_valuation_method", nullable = false, length = 16)
    private String inventoryValuationMethod = "WAVG";

    /**
     * Partial overrides of global default account codes (settings keys → CoA code).
     * Empty map means all system defaults apply.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "account_map_overrides", nullable = false, columnDefinition = "jsonb")
    private Map<String, String> accountMapOverrides = new LinkedHashMap<>();

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    @Column(name = "updated_by", length = 120)
    private String updatedBy;

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public String getShopId() {
        return shopId;
    }

    public void setShopId(String shopId) {
        this.shopId = shopId;
    }

    public String getInventoryValuationMethod() {
        return inventoryValuationMethod;
    }

    public void setInventoryValuationMethod(String inventoryValuationMethod) {
        this.inventoryValuationMethod = inventoryValuationMethod;
    }

    public Map<String, String> getAccountMapOverrides() {
        return accountMapOverrides;
    }

    public void setAccountMapOverrides(Map<String, String> accountMapOverrides) {
        this.accountMapOverrides = accountMapOverrides != null ? accountMapOverrides : new LinkedHashMap<>();
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }
}
