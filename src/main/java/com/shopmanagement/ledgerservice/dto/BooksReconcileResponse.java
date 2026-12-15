package com.shopmanagement.ledgerservice.dto;

import java.time.LocalDate;

/**
 * Surfaces control-account differences. Never silent-plugs — callers must post
 * adjustment vouchers when differences are material.
 */
public record BooksReconcileResponse(
        LocalDate asOf,
        PartyReconcileResponse.ControlCompare debtors,
        PartyReconcileResponse.ControlCompare creditors,
        InventoryCompare inventory,
        CashBankCompare cash,
        CashBankCompare bank,
        String note) {

    public record InventoryCompare(
            String controlAccountCode,
            double glBalance,
            Double externalValuation,
            Double difference,
            boolean externalProvided,
            String note) {
    }

    public record CashBankCompare(
            String controlAccountCode,
            double glBookBalance,
            Double externalStatementBalance,
            Double difference,
            boolean externalProvided,
            String note) {
    }
}
