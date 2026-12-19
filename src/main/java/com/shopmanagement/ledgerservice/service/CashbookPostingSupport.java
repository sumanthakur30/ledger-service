package com.shopmanagement.ledgerservice.service;

import java.time.LocalDate;
import java.time.LocalDateTime;

import com.shopmanagement.ledgerservice.model.LedgerVoucher;
import com.shopmanagement.ledgerservice.model.LedgerVoucherLine;

/** Shared reverse-and-repost helpers for cashbook operational vouchers. */
final class CashbookPostingSupport {

    private CashbookPostingSupport() {}

    static void assertNotReconciled(LedgerVoucher voucher) {
        if (voucher == null || voucher.getLines() == null) {
            return;
        }
        for (LedgerVoucherLine line : voucher.getLines()) {
            if (Boolean.TRUE.equals(line.getReconciled())) {
                throw new IllegalArgumentException(
                        "This transaction is reconciled. Unreconcile the cash/bank line before editing or voiding.");
            }
        }
    }

    static LedgerVoucher reverse(
            LedgerVoucher original,
            Long tenantId,
            String shopId,
            String voucherNumber,
            String sourceType,
            Long sourceId,
            String narration) {
        LedgerVoucher reverse = new LedgerVoucher();
        reverse.setTenantId(tenantId);
        reverse.setShopId(shopId);
        reverse.setBranchId(original.getBranchId());
        reverse.setVoucherNumber(voucherNumber);
        reverse.setVoucherDate(LocalDate.now());
        reverse.setVoucherType("JOURNAL");
        reverse.setStatus("POSTED");
        reverse.setPostedAt(LocalDateTime.now());
        reverse.setSourceType(sourceType);
        reverse.setSourceId(sourceId);
        reverse.setNarration(narration);
        int lineNo = 1;
        double debit = 0;
        double credit = 0;
        for (LedgerVoucherLine ol : original.getLines()) {
            reverse.addLine(line(ol.getAccountId(), safe(ol.getCredit()), safe(ol.getDebit()), "Reversal", lineNo++));
            debit += safe(ol.getCredit());
            credit += safe(ol.getDebit());
        }
        reverse.setTotalDebit(round2(debit));
        reverse.setTotalCredit(round2(credit));
        return reverse;
    }

    static LedgerVoucherLine line(Long accountId, double debit, double credit, String narration, int lineNo) {
        LedgerVoucherLine line = new LedgerVoucherLine();
        line.setAccountId(accountId);
        line.setDebit(round2(debit));
        line.setCredit(round2(credit));
        line.setLineNarration(narration);
        line.setLineNo(lineNo);
        return line;
    }

    static double safe(Double value) {
        return value == null ? 0.0 : value;
    }

    static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    static String uniqueNumber(String prefix, Long id) {
        return prefix + id + "-" + System.currentTimeMillis();
    }
}
