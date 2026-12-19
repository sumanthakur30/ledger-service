package com.shopmanagement.ledgerservice.dto;

import java.util.List;
import java.util.Map;

public record CashbookDashboardResponse(
        String fromDate,
        String toDate,
        double cashInHand,
        double bankBalance,
        double periodIncome,
        double periodExpense,
        double netCashFlow,
        long pendingTransactions,
        double receivables,
        double payables,
        List<NamedAmount> expenseCategories,
        List<NamedAmount> paymentModes,
        List<DailyFlow> dailyTrend) {

    public record NamedAmount(String name, double amount) {}

    public record DailyFlow(String date, double income, double expense) {}

    public static NamedAmount named(String name, double amount) {
        return new NamedAmount(name, amount);
    }

    public static Map<String, Double> empty() {
        return Map.of();
    }
}
