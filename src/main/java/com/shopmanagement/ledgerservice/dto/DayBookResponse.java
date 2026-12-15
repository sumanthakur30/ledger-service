package com.shopmanagement.ledgerservice.dto;

import java.time.LocalDate;
import java.util.List;

/** All POSTED vouchers for a single calendar day (day book / journal register). */
public record DayBookResponse(
        LocalDate date,
        int voucherCount,
        double totalDebit,
        double totalCredit,
        List<DayBookVoucher> vouchers,
        String note) {

    public record DayBookVoucher(
            Long voucherId,
            String voucherNumber,
            String voucherType,
            String narration,
            String sourceType,
            Long sourceId,
            double totalDebit,
            double totalCredit,
            List<DayBookLine> lines) {
    }

    public record DayBookLine(
            Long lineId,
            Long accountId,
            String accountCode,
            String accountName,
            String lineNarration,
            Long partyId,
            String partyType,
            double debit,
            double credit) {
    }
}
