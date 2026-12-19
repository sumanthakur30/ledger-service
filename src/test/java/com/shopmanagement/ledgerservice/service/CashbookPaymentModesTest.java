package com.shopmanagement.ledgerservice.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CashbookPaymentModesTest {

    @Test
    void cashExpenseCreditsCashAndUpiCreditsBank() {
        assertEquals("1000", CashbookPaymentModes.expenseCreditAccount("CASH", null));
        assertEquals("1010", CashbookPaymentModes.expenseCreditAccount("UPI", null));
        assertEquals("1010", CashbookPaymentModes.expenseCreditAccount("NEFT", null));
        assertEquals("2000", CashbookPaymentModes.expenseCreditAccount("CREDIT", null));
        assertEquals("1010", CashbookPaymentModes.expenseCreditAccount("CHEQUE", null));
    }

    @Test
    void incomeDebitsCashBankOrDebtors() {
        assertEquals("1000", CashbookPaymentModes.incomeDebitAccount("CASH", null));
        assertEquals("1010", CashbookPaymentModes.incomeDebitAccount("IMPS", null));
        assertEquals("1100", CashbookPaymentModes.incomeDebitAccount("AR", null));
    }

    @Test
    void existingBankModeStillAccepted() {
        assertTrue(CashbookPaymentModes.EXPENSE.contains("BANK"));
        assertTrue(CashbookPaymentModes.INCOME.contains("BANK"));
        assertTrue(CashbookPaymentModes.EXPENSE.contains("CASH"));
        assertFalse(CashbookPaymentModes.EXPENSE.contains("AR"));
    }

    @Test
    void overrideAccountWins() {
        assertEquals("1010", CashbookPaymentModes.expenseCreditAccount("CASH", "1010"));
    }
}
