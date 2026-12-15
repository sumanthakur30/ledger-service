package com.shopmanagement.ledgerservice.dto;

import java.time.LocalDate;
import java.util.List;

/** Outstanding party balances as of a date (POSTED party-tagged lines only). */
public record PartyOutstandingResponse(
        LocalDate asOf,
        String partyType,
        List<PartyOutstandingRow> parties,
        double totalOutstanding) {

    public record PartyOutstandingRow(
            String partyType,
            Long partyId,
            double balance) {
    }
}
