package com.shopmanagement.ledgerservice.service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Pure party sub-ledger math: running balances, outstanding, FIFO ageing buckets.
 * CUSTOMER (AR): debit increases outstanding; SUPPLIER (AP): credit increases outstanding.
 */
public final class PartySubLedgerMath {

    public static final int BUCKET_0_30 = 0;
    public static final int BUCKET_31_60 = 1;
    public static final int BUCKET_61_90 = 2;
    public static final int BUCKET_90_PLUS = 3;

    private PartySubLedgerMath() {
    }

    public record PartyLine(
            Long lineId,
            Long voucherId,
            String voucherNumber,
            LocalDate voucherDate,
            String voucherType,
            String narration,
            String sourceType,
            Long sourceId,
            String partyType,
            Long partyId,
            double debit,
            double credit) {
    }

    public record StatementLine(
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

    public record OutstandingRow(
            String partyType,
            Long partyId,
            double balance) {
    }

    public record AgeingBuckets(
            double bucket0to30,
            double bucket31to60,
            double bucket61to90,
            double bucket90Plus,
            double total) {
        public static AgeingBuckets zero() {
            return new AgeingBuckets(0, 0, 0, 0, 0);
        }
    }

    public record AgeingRow(
            String partyType,
            Long partyId,
            AgeingBuckets buckets) {
    }

    /** Signed outstanding delta for one line (positive = party owes / we owe). */
    public static double outstandingDelta(String partyType, double debit, double credit) {
        if (PartyLineSupport.isSupplier(partyType)) {
            return round2(credit - debit);
        }
        // CUSTOMER (and any other treated as AR)
        return round2(debit - credit);
    }

    public static double sumOutstanding(List<PartyLine> lines, String partyType, Long partyId) {
        double sum = 0;
        if (lines == null) {
            return 0;
        }
        for (PartyLine line : lines) {
            if (line == null || line.partyId() == null || line.partyType() == null) {
                continue;
            }
            if (partyType != null && !partyType.equals(PartyLineSupport.normalize(line.partyType()))) {
                continue;
            }
            if (partyId != null && !partyId.equals(line.partyId())) {
                continue;
            }
            sum = round2(sum + outstandingDelta(line.partyType(), line.debit(), line.credit()));
        }
        return sum;
    }

    public static List<OutstandingRow> outstandingByParty(List<PartyLine> lines, String partyTypeFilter) {
        Map<String, Double> totals = new LinkedHashMap<>();
        if (lines != null) {
            for (PartyLine line : lines) {
                if (line == null || line.partyId() == null) {
                    continue;
                }
                String type = PartyLineSupport.normalize(line.partyType());
                if (type == null) {
                    continue;
                }
                if (partyTypeFilter != null && !partyTypeFilter.equals(type)) {
                    continue;
                }
                String key = type + ":" + line.partyId();
                totals.merge(key, outstandingDelta(type, line.debit(), line.credit()), Double::sum);
            }
        }
        List<OutstandingRow> rows = new ArrayList<>();
        for (Map.Entry<String, Double> e : totals.entrySet()) {
            double bal = round2(e.getValue());
            if (Math.abs(bal) <= 0.009) {
                continue;
            }
            String[] parts = e.getKey().split(":", 2);
            rows.add(new OutstandingRow(parts[0], Long.parseLong(parts[1]), bal));
        }
        rows.sort(Comparator
                .comparing(OutstandingRow::partyType)
                .thenComparing(OutstandingRow::partyId));
        return rows;
    }

    /**
     * Statement lines for one party in [from, to], with opening balance before from
     * and running outstanding after each line.
     */
    public static List<StatementLine> statement(
            List<PartyLine> allLines,
            String partyType,
            Long partyId,
            LocalDate from,
            LocalDate to) {
        Objects.requireNonNull(partyType, "partyType");
        Objects.requireNonNull(partyId, "partyId");
        LocalDate fromDate = from != null ? from : LocalDate.of(2000, 1, 1);
        LocalDate toDate = to != null ? to : LocalDate.of(2100, 12, 31);

        List<PartyLine> filtered = new ArrayList<>();
        if (allLines != null) {
            for (PartyLine line : allLines) {
                if (line == null || line.partyId() == null || line.voucherDate() == null) {
                    continue;
                }
                if (!partyType.equals(PartyLineSupport.normalize(line.partyType()))) {
                    continue;
                }
                if (!partyId.equals(line.partyId())) {
                    continue;
                }
                filtered.add(line);
            }
        }
        filtered.sort(Comparator
                .comparing(PartyLine::voucherDate, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(PartyLine::voucherId, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(PartyLine::lineId, Comparator.nullsLast(Comparator.naturalOrder())));

        double running = 0;
        List<StatementLine> out = new ArrayList<>();
        for (PartyLine line : filtered) {
            double delta = outstandingDelta(line.partyType(), line.debit(), line.credit());
            if (line.voucherDate().isBefore(fromDate)) {
                running = round2(running + delta);
                continue;
            }
            if (line.voucherDate().isAfter(toDate)) {
                continue;
            }
            running = round2(running + delta);
            out.add(new StatementLine(
                    line.lineId(),
                    line.voucherId(),
                    line.voucherNumber(),
                    line.voucherDate(),
                    line.voucherType(),
                    line.narration(),
                    line.sourceType(),
                    line.sourceId(),
                    round2(line.debit()),
                    round2(line.credit()),
                    running));
        }
        return out;
    }

    public static double openingBalance(
            List<PartyLine> allLines, String partyType, Long partyId, LocalDate from) {
        LocalDate fromDate = from != null ? from : LocalDate.of(2000, 1, 1);
        double opening = 0;
        if (allLines == null) {
            return 0;
        }
        for (PartyLine line : allLines) {
            if (line == null || line.partyId() == null || line.voucherDate() == null) {
                continue;
            }
            if (!partyType.equals(PartyLineSupport.normalize(line.partyType()))) {
                continue;
            }
            if (!partyId.equals(line.partyId())) {
                continue;
            }
            if (line.voucherDate().isBefore(fromDate)) {
                opening = round2(opening + outstandingDelta(line.partyType(), line.debit(), line.credit()));
            }
        }
        return opening;
    }

    /**
     * FIFO ageing of open outstanding: apply settlements against oldest increases,
     * then bucket remaining open increases by age vs asOf.
     */
    public static AgeingBuckets ageParty(List<PartyLine> lines, String partyType, Long partyId, LocalDate asOf) {
        LocalDate asOfDate = asOf != null ? asOf : LocalDate.now();
        List<PartyLine> filtered = new ArrayList<>();
        if (lines != null) {
            for (PartyLine line : lines) {
                if (line == null || line.partyId() == null || line.voucherDate() == null) {
                    continue;
                }
                if (!partyType.equals(PartyLineSupport.normalize(line.partyType()))) {
                    continue;
                }
                if (!partyId.equals(line.partyId())) {
                    continue;
                }
                if (line.voucherDate().isAfter(asOfDate)) {
                    continue;
                }
                filtered.add(line);
            }
        }
        filtered.sort(Comparator
                .comparing(PartyLine::voucherDate, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(PartyLine::voucherId, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(PartyLine::lineId, Comparator.nullsLast(Comparator.naturalOrder())));

        // Open increase slices: (date, remaining amount)
        List<OpenSlice> open = new ArrayList<>();
        for (PartyLine line : filtered) {
            double delta = outstandingDelta(line.partyType(), line.debit(), line.credit());
            if (delta > 0.009) {
                open.add(new OpenSlice(line.voucherDate(), delta));
            } else if (delta < -0.009) {
                applySettlement(open, -delta);
            }
        }

        double[] buckets = new double[4];
        for (OpenSlice slice : open) {
            if (slice.remaining <= 0.009) {
                continue;
            }
            long days = ChronoUnit.DAYS.between(slice.date, asOfDate);
            int idx;
            if (days <= 30) {
                idx = BUCKET_0_30;
            } else if (days <= 60) {
                idx = BUCKET_31_60;
            } else if (days <= 90) {
                idx = BUCKET_61_90;
            } else {
                idx = BUCKET_90_PLUS;
            }
            buckets[idx] = round2(buckets[idx] + slice.remaining);
        }
        double total = round2(buckets[0] + buckets[1] + buckets[2] + buckets[3]);
        return new AgeingBuckets(buckets[0], buckets[1], buckets[2], buckets[3], total);
    }

    public static List<AgeingRow> ageAll(List<PartyLine> lines, String partyTypeFilter, LocalDate asOf) {
        Map<String, Boolean> seen = new LinkedHashMap<>();
        if (lines != null) {
            for (PartyLine line : lines) {
                if (line == null || line.partyId() == null) {
                    continue;
                }
                String type = PartyLineSupport.normalize(line.partyType());
                if (type == null) {
                    continue;
                }
                if (partyTypeFilter != null && !partyTypeFilter.equals(type)) {
                    continue;
                }
                seen.putIfAbsent(type + ":" + line.partyId(), Boolean.TRUE);
            }
        }
        List<AgeingRow> rows = new ArrayList<>();
        for (String key : seen.keySet()) {
            String[] parts = key.split(":", 2);
            String type = parts[0];
            Long partyId = Long.parseLong(parts[1]);
            AgeingBuckets buckets = ageParty(lines, type, partyId, asOf);
            if (buckets.total() <= 0.009) {
                continue;
            }
            rows.add(new AgeingRow(type, partyId, buckets));
        }
        rows.sort(Comparator
                .comparing(AgeingRow::partyType)
                .thenComparing(AgeingRow::partyId));
        return rows;
    }

    private static void applySettlement(List<OpenSlice> open, double settlement) {
        double remaining = settlement;
        for (OpenSlice slice : open) {
            if (remaining <= 0.009) {
                break;
            }
            if (slice.remaining <= 0.009) {
                continue;
            }
            double apply = Math.min(slice.remaining, remaining);
            slice.remaining = round2(slice.remaining - apply);
            remaining = round2(remaining - apply);
        }
        // Excess settlement (advance) is ignored for ageing of positive outstanding.
    }

    private static final class OpenSlice {
        final LocalDate date;
        double remaining;

        OpenSlice(LocalDate date, double remaining) {
            this.date = date;
            this.remaining = remaining;
        }
    }

    public static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
