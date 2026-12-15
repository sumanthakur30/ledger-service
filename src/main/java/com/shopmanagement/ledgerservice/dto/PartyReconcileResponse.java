package com.shopmanagement.ledgerservice.dto;

import java.time.LocalDate;

/**
 * Compares GL control accounts 1100 / 2000 to the sum of party sub-ledger balances.
 * Difference = untagged control activity (legacy posts, cash-only, or missing party ids).
 */
public record PartyReconcileResponse(
        LocalDate asOf,
        ControlCompare debtors,
        ControlCompare creditors) {

    public record ControlCompare(
            String controlAccountCode,
            String partyType,
            double glBalance,
            double partySum,
            double difference) {
    }
}
