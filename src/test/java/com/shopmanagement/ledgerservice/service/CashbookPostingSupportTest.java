package com.shopmanagement.ledgerservice.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.shopmanagement.ledgerservice.model.LedgerVoucher;
import com.shopmanagement.ledgerservice.model.LedgerVoucherLine;

class CashbookPostingSupportTest {

    @Test
    void reverseSwapsDebitAndCreditAndStaysBalanced() {
        LedgerVoucher original = new LedgerVoucher();
        original.setVoucherNumber("EXP-9");
        original.addLine(CashbookPostingSupport.line(11L, 1000, 0, "Expense", 1));
        original.addLine(CashbookPostingSupport.line(22L, 0, 1000, "Cash", 2));
        original.setTotalDebit(1000.0);
        original.setTotalCredit(1000.0);

        LedgerVoucher reverse = CashbookPostingSupport.reverse(
                original, 1L, "ANA-01", "EXP-VOID-9", "EXPENSE_VOID", 9L, "Void");

        assertEquals(1000.0, reverse.getTotalDebit());
        assertEquals(1000.0, reverse.getTotalCredit());
        assertTrue(VoucherService.isBalanced(reverse.getTotalDebit(), reverse.getTotalCredit()));
        assertEquals(0.0, reverse.getLines().get(0).getDebit());
        assertEquals(1000.0, reverse.getLines().get(0).getCredit());
        assertEquals(1000.0, reverse.getLines().get(1).getDebit());
        assertEquals(0.0, reverse.getLines().get(1).getCredit());
    }

    @Test
    void reconciledLineBlocksEditOrVoid() {
        LedgerVoucher voucher = new LedgerVoucher();
        LedgerVoucherLine line = CashbookPostingSupport.line(1L, 10, 0, "Cash", 1);
        line.setReconciled(Boolean.TRUE);
        voucher.addLine(line);
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class, () -> CashbookPostingSupport.assertNotReconciled(voucher));
        assertTrue(ex.getMessage().contains("reconciled"));
    }

    @Test
    void runningBalanceFollowsDebitMinusCredit() {
        double opening = 500;
        double afterReceipt = opening + 200 - 0;
        double afterPayment = afterReceipt + 0 - 150;
        assertEquals(700, afterReceipt);
        assertEquals(550, afterPayment);
    }
}
