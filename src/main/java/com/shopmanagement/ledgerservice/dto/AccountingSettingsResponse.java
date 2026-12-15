package com.shopmanagement.ledgerservice.dto;

import java.util.Map;

/** Shop accounting settings with effective (defaults ∪ overrides) account map. */
public class AccountingSettingsResponse {

    private String inventoryValuationMethod;
    private Map<String, String> accountMap;
    private Map<String, String> accountMapOverrides;

    public AccountingSettingsResponse() {
    }

    public AccountingSettingsResponse(
            String inventoryValuationMethod,
            Map<String, String> accountMap,
            Map<String, String> accountMapOverrides) {
        this.inventoryValuationMethod = inventoryValuationMethod;
        this.accountMap = accountMap;
        this.accountMapOverrides = accountMapOverrides;
    }

    public String getInventoryValuationMethod() {
        return inventoryValuationMethod;
    }

    public void setInventoryValuationMethod(String inventoryValuationMethod) {
        this.inventoryValuationMethod = inventoryValuationMethod;
    }

    public Map<String, String> getAccountMap() {
        return accountMap;
    }

    public void setAccountMap(Map<String, String> accountMap) {
        this.accountMap = accountMap;
    }

    public Map<String, String> getAccountMapOverrides() {
        return accountMapOverrides;
    }

    public void setAccountMapOverrides(Map<String, String> accountMapOverrides) {
        this.accountMapOverrides = accountMapOverrides;
    }
}
