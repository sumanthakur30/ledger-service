package com.shopmanagement.ledgerservice.service;

import java.util.Locale;
import java.util.Set;

/** Payment modes for cashbook expense/income. BANK and CREDIT/AR stay for existing rows. */
public final class CashbookPaymentModes {

    public static final Set<String> EXPENSE = Set.of(
            "CASH", "BANK", "UPI", "NEFT", "RTGS", "IMPS", "CHEQUE",
            "DEBIT_CARD", "CREDIT_CARD", "BANK_TRANSFER", "OTHER", "CREDIT");

    public static final Set<String> INCOME = Set.of(
            "CASH", "BANK", "UPI", "NEFT", "RTGS", "IMPS", "CHEQUE",
            "DEBIT_CARD", "CREDIT_CARD", "BANK_TRANSFER", "OTHER", "AR");

    private CashbookPaymentModes() {}

    public static String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    public static boolean isCash(String mode) {
        return "CASH".equals(normalize(mode));
    }

    public static boolean isCreditExpense(String mode) {
        return "CREDIT".equals(normalize(mode));
    }

    public static boolean isReceivableIncome(String mode) {
        return "AR".equals(normalize(mode));
    }

    public static boolean isCheque(String mode) {
        return "CHEQUE".equals(normalize(mode));
    }

    public static String expenseCreditAccount(String mode, String override) {
        if (override != null && !override.isBlank()) {
            return override.trim();
        }
        String normalized = normalize(mode);
        if (isCash(normalized)) {
            return ExpenseEntryService.CODE_CASH;
        }
        if (isCreditExpense(normalized)) {
            return ExpenseEntryService.CODE_CREDITORS;
        }
        return ExpenseEntryService.CODE_BANK;
    }

    public static String incomeDebitAccount(String mode, String override) {
        if (override != null && !override.isBlank()) {
            return override.trim();
        }
        String normalized = normalize(mode);
        if (isCash(normalized)) {
            return OtherIncomeService.CODE_CASH;
        }
        if (isReceivableIncome(normalized)) {
            return OtherIncomeService.CODE_DEBTORS;
        }
        return OtherIncomeService.CODE_BANK;
    }
}
