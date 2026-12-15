package com.shopmanagement.ledgerservice.dto;

import java.util.Map;

/** Partial update of shop accounting settings. Null fields are left unchanged. */
public class UpdateAccountingSettingsRequest {

    /** WAVG or FIFO. Null = leave unchanged. */
    private String inventoryValuationMethod;

    /**
     * Full replacement of stored overrides when non-null (pass empty map to clear).
     * Only known GlobalAccountMap keys are kept.
     */
    private Map<String, String> accountMapOverrides;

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
        this.accountMapOverrides = accountMapOverrides;
    }
}
