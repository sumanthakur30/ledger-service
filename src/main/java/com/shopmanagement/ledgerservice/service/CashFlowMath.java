package com.shopmanagement.ledgerservice.service;

/**
 * Pure helpers for indirect cash-flow bridging: profit ± working-capital changes
 * vs actual cash/bank movement. Differences are returned, never zeroed.
 */
public final class CashFlowMath {

    private CashFlowMath() {
    }

    /**
     * Asset increase (AR, stock) uses cash; liability increase (AP) provides cash.
     * Implied operating cash ≈ profit − ΔAR + ΔAP − ΔInventory.
     */
    public static double impliedOperatingCash(
            double netProfit,
            double changeInDebtors,
            double changeInCreditors,
            double changeInInventory) {
        return round2(netProfit - changeInDebtors + changeInCreditors - changeInInventory);
    }

    /** Positive = actual cash movement exceeds implied operating cash. */
    public static double unexplainedDifference(double netCashMovement, double impliedOperatingCash) {
        return round2(netCashMovement - impliedOperatingCash);
    }

    public static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
