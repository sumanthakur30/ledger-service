package com.shopmanagement.ledgerservice.dto;

import java.time.LocalDate;
import java.util.List;

/** Party sub-ledger statement with opening + running outstanding. */
public record PartyStatementResponse(
        String partyType,
        Long partyId,
        LocalDate fromDate,
        LocalDate toDate,
        double openingBalance,
        double periodDebit,
        double periodCredit,
        double closingBalance,
        List<PartyStatementLine> lines) {

    public record PartyStatementLine(
            Long lineId,
            Long voucherId,
            String voucherNumber,
            LocalDate voucherDate,
            String voucherType,
            String narration,
            String sourceType,
            Long sourceId,
            double debit,
            double credit,
            double runningBalance) {
    }
}
