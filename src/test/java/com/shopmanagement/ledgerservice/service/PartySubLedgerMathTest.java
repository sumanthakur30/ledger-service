package com.shopmanagement.ledgerservice.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.shopmanagement.ledgerservice.service.PartySubLedgerMath.AgeingBuckets;
import com.shopmanagement.ledgerservice.service.PartySubLedgerMath.OutstandingRow;
import com.shopmanagement.ledgerservice.service.PartySubLedgerMath.PartyLine;
import com.shopmanagement.ledgerservice.service.PartySubLedgerMath.StatementLine;

class PartySubLedgerMathTest {

    @Test
    void customerOutstandingIsDebitMinusCredit() {
        assertEquals(100.0, PartySubLedgerMath.outstandingDelta(PartyLineSupport.CUSTOMER, 100, 0), 0.001);
        assertEquals(40.0, PartySubLedgerMath.outstandingDelta(PartyLineSupport.CUSTOMER, 100, 60), 0.001);
    }

    @Test
    void supplierOutstandingIsCreditMinusDebit() {
        assertEquals(250.0, PartySubLedgerMath.outstandingDelta(PartyLineSupport.SUPPLIER, 0, 250), 0.001);
        assertEquals(100.0, PartySubLedgerMath.outstandingDelta(PartyLineSupport.SUPPLIER, 150, 250), 0.001);
    }

    @Test
    void statementTracksRunningBalanceWithOpening() {
        List<PartyLine> lines = List.of(
                line(1L, LocalDate.of(2026, 1, 10), PartyLineSupport.CUSTOMER, 7L, 200, 0),
                line(2L, LocalDate.of(2026, 2, 5), PartyLineSupport.CUSTOMER, 7L, 0, 50),
                line(3L, LocalDate.of(2026, 2, 20), PartyLineSupport.CUSTOMER, 7L, 80, 0));

        double opening = PartySubLedgerMath.openingBalance(
                lines, PartyLineSupport.CUSTOMER, 7L, LocalDate.of(2026, 2, 1));
        assertEquals(200.0, opening, 0.001);

        List<StatementLine> stmt = PartySubLedgerMath.statement(
                lines, PartyLineSupport.CUSTOMER, 7L,
                LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 28));
        assertEquals(2, stmt.size());
        assertEquals(150.0, stmt.get(0).runningBalance(), 0.001);
        assertEquals(230.0, stmt.get(1).runningBalance(), 0.001);
    }

    @Test
    void outstandingByPartySkipsZeroBalances() {
        List<PartyLine> lines = List.of(
                line(1L, LocalDate.of(2026, 3, 1), PartyLineSupport.CUSTOMER, 1L, 100, 0),
                line(2L, LocalDate.of(2026, 3, 2), PartyLineSupport.CUSTOMER, 1L, 0, 100),
                line(3L, LocalDate.of(2026, 3, 3), PartyLineSupport.SUPPLIER, 9L, 0, 40));

        List<OutstandingRow> rows = PartySubLedgerMath.outstandingByParty(lines, null);
        assertEquals(1, rows.size());
        assertEquals(PartyLineSupport.SUPPLIER, rows.get(0).partyType());
        assertEquals(9L, rows.get(0).partyId());
        assertEquals(40.0, rows.get(0).balance(), 0.001);
    }

    @Test
    void ageingUsesFifoAgainstOldestIncreases() {
        LocalDate asOf = LocalDate.of(2026, 6, 1);
        List<PartyLine> lines = List.of(
                // 100 days old increase
                line(1L, LocalDate.of(2026, 2, 21), PartyLineSupport.CUSTOMER, 3L, 100, 0),
                // 45 days old increase
                line(2L, LocalDate.of(2026, 4, 17), PartyLineSupport.CUSTOMER, 3L, 50, 0),
                // settlement clears oldest 80
                line(3L, LocalDate.of(2026, 5, 20), PartyLineSupport.CUSTOMER, 3L, 0, 80));

        AgeingBuckets buckets = PartySubLedgerMath.ageParty(
                lines, PartyLineSupport.CUSTOMER, 3L, asOf);
        // Remaining of oldest: 20 → 90+; full 50 → 31–60
        assertEquals(0.0, buckets.bucket0to30(), 0.001);
        assertEquals(50.0, buckets.bucket31to60(), 0.001);
        assertEquals(0.0, buckets.bucket61to90(), 0.001);
        assertEquals(20.0, buckets.bucket90Plus(), 0.001);
        assertEquals(70.0, buckets.total(), 0.001);
    }

    @Test
    void supplierAgeingBucketsOpenCredits() {
        LocalDate asOf = LocalDate.of(2026, 4, 10);
        List<PartyLine> lines = List.of(
                line(1L, LocalDate.of(2026, 4, 1), PartyLineSupport.SUPPLIER, 5L, 0, 30),
                line(2L, LocalDate.of(2026, 2, 1), PartyLineSupport.SUPPLIER, 5L, 0, 70),
                line(3L, LocalDate.of(2026, 3, 15), PartyLineSupport.SUPPLIER, 5L, 40, 0));

        AgeingBuckets buckets = PartySubLedgerMath.ageParty(
                lines, PartyLineSupport.SUPPLIER, 5L, asOf);
        // FIFO: pay 40 against Feb 70 → 30 left in 61–90; Apr 30 in 0–30
        assertEquals(30.0, buckets.bucket0to30(), 0.001);
        assertTrue(buckets.bucket61to90() > 0 || buckets.bucket90Plus() > 0);
        assertEquals(60.0, buckets.total(), 0.001);
    }

    private static PartyLine line(
            Long id, LocalDate date, String type, Long partyId, double debit, double credit) {
        return new PartyLine(
                id, id, "V-" + id, date, "JOURNAL", "n", "SRC", id, type, partyId, debit, credit);
    }
}
