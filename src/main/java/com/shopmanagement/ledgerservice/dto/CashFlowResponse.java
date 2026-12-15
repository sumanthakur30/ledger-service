package com.shopmanagement.ledgerservice.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Indirect-style cash flow from posted GL. Differences between implied operating cash
 * and actual cash/bank movement are surfaced — never auto-plugged.
 */
public record CashFlowResponse(
        LocalDate fromDate,
        LocalDate toDate,
        double accrualNetProfit,
        double changeInDebtors,
        double changeInCreditors,
        double changeInInventory,
        double impliedOperatingCash,
        double cashIn,
        double cashOut,
        double netCashMovement,
        double cashOpening,
        double cashClosing,
        double unexplainedDifference,
        List<CashFlowSection> sections,
        String note) {

    public record CashFlowSection(String name, List<CashFlowLine> lines, double total) {
    }

    public record CashFlowLine(String label, double amount) {
    }
}
