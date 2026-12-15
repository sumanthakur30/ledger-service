package com.shopmanagement.ledgerservice.dto;

import java.time.LocalDate;

/**
 * Cash movement (1000/1010) vs accrual net profit for the same period.
 * {@code difference} = netCashMovement − accrualNetProfit (surfaced, never plugged).
 */
public record CashVsProfitResponse(
        LocalDate fromDate,
        LocalDate toDate,
        double cashOpening,
        double cashIn,
        double cashOut,
        double netCashMovement,
        double cashClosing,
        double accrualNetProfit,
        double difference,
        String note) {
}
