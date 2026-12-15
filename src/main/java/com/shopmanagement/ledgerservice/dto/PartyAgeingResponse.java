package com.shopmanagement.ledgerservice.dto;

import java.time.LocalDate;
import java.util.List;

/** FIFO ageing of open party outstanding into 0–30 / 31–60 / 61–90 / 90+ day buckets. */
public record PartyAgeingResponse(
        LocalDate asOf,
        String partyType,
        List<PartyAgeingRow> parties,
        PartyAgeingBuckets totals) {

    public record PartyAgeingRow(
            String partyType,
            Long partyId,
            double bucket0to30,
            double bucket31to60,
            double bucket61to90,
            double bucket90Plus,
            double total) {
    }

    public record PartyAgeingBuckets(
            double bucket0to30,
            double bucket31to60,
            double bucket61to90,
            double bucket90Plus,
            double total) {
    }
}
