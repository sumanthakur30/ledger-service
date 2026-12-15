package com.shopmanagement.ledgerservice.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shopmanagement.ledgerservice.dto.PartyAgeingResponse;
import com.shopmanagement.ledgerservice.dto.PartyAgeingResponse.PartyAgeingBuckets;
import com.shopmanagement.ledgerservice.dto.PartyAgeingResponse.PartyAgeingRow;
import com.shopmanagement.ledgerservice.dto.PartyOutstandingResponse;
import com.shopmanagement.ledgerservice.dto.PartyOutstandingResponse.PartyOutstandingRow;
import com.shopmanagement.ledgerservice.dto.PartyReconcileResponse;
import com.shopmanagement.ledgerservice.dto.PartyReconcileResponse.ControlCompare;
import com.shopmanagement.ledgerservice.dto.PartyStatementResponse;
import com.shopmanagement.ledgerservice.dto.PartyStatementResponse.PartyStatementLine;
import com.shopmanagement.ledgerservice.filter.RequestIdFilter;
import com.shopmanagement.ledgerservice.model.LedgerAccount;
import com.shopmanagement.ledgerservice.model.LedgerVoucher;
import com.shopmanagement.ledgerservice.model.LedgerVoucherLine;
import com.shopmanagement.ledgerservice.repository.LedgerAccountRepository;
import com.shopmanagement.ledgerservice.repository.LedgerVoucherRepository;
import com.shopmanagement.ledgerservice.service.PartySubLedgerMath.AgeingBuckets;
import com.shopmanagement.ledgerservice.service.PartySubLedgerMath.AgeingRow;
import com.shopmanagement.ledgerservice.service.PartySubLedgerMath.OutstandingRow;
import com.shopmanagement.ledgerservice.service.PartySubLedgerMath.PartyLine;
import com.shopmanagement.ledgerservice.service.PartySubLedgerMath.StatementLine;

/**
 * Party sub-ledger reports over POSTED voucher lines tagged with party_id / party_type.
 */
@Service
public class PartySubLedgerService {

    public static final String CODE_DEBTORS = "1100";
    public static final String CODE_CREDITORS = "2000";

    private final LedgerVoucherRepository voucherRepository;
    private final LedgerAccountRepository accountRepository;

    public PartySubLedgerService(
            LedgerVoucherRepository voucherRepository,
            LedgerAccountRepository accountRepository) {
        this.voucherRepository = voucherRepository;
        this.accountRepository = accountRepository;
    }

    @Transactional(readOnly = true)
    public PartyStatementResponse statement(
            String partyType, Long partyId, LocalDate from, LocalDate to) {
        requireAccess();
        String type = requirePartyType(partyType);
        if (partyId == null || partyId <= 0) {
            throw new IllegalArgumentException("partyId is required");
        }
        LocalDate fromDate = from != null ? from : LocalDate.now().withDayOfMonth(1);
        LocalDate toDate = to != null ? to : LocalDate.now();
        if (toDate.isBefore(fromDate)) {
            throw new IllegalArgumentException("to must be on or after from");
        }

        List<PartyLine> lines = loadPartyLines(LocalDate.of(2000, 1, 1), toDate, type, partyId);
        double opening = PartySubLedgerMath.openingBalance(lines, type, partyId, fromDate);
        List<StatementLine> stmt = PartySubLedgerMath.statement(lines, type, partyId, fromDate, toDate);

        double periodDebit = 0;
        double periodCredit = 0;
        List<PartyStatementLine> out = new ArrayList<>();
        for (StatementLine s : stmt) {
            periodDebit = PartySubLedgerMath.round2(periodDebit + s.debit());
            periodCredit = PartySubLedgerMath.round2(periodCredit + s.credit());
            out.add(new PartyStatementLine(
                    s.lineId(), s.voucherId(), s.voucherNumber(), s.voucherDate(), s.voucherType(),
                    s.narration(), s.sourceType(), s.sourceId(), s.debit(), s.credit(), s.runningBalance()));
        }
        double closing = out.isEmpty()
                ? opening
                : out.get(out.size() - 1).runningBalance();

        return new PartyStatementResponse(
                type, partyId, fromDate, toDate, opening, periodDebit, periodCredit, closing, out);
    }

    @Transactional(readOnly = true)
    public PartyOutstandingResponse outstanding(String partyType, Long partyId, LocalDate asOf) {
        requireAccess();
        String type = partyType == null || partyType.isBlank() ? null : requirePartyType(partyType);
        LocalDate asOfDate = asOf != null ? asOf : LocalDate.now();

        List<PartyLine> lines = loadPartyLines(LocalDate.of(2000, 1, 1), asOfDate, type, partyId);
        List<OutstandingRow> rows = PartySubLedgerMath.outstandingByParty(lines, type);
        if (partyId != null && partyId > 0) {
            rows = rows.stream().filter(r -> partyId.equals(r.partyId())).toList();
        }

        List<PartyOutstandingRow> out = new ArrayList<>();
        double total = 0;
        for (OutstandingRow row : rows) {
            out.add(new PartyOutstandingRow(row.partyType(), row.partyId(), row.balance()));
            total = PartySubLedgerMath.round2(total + row.balance());
        }
        return new PartyOutstandingResponse(asOfDate, type, out, total);
    }

    @Transactional(readOnly = true)
    public PartyAgeingResponse ageing(String partyType, Long partyId, LocalDate asOf) {
        requireAccess();
        String type = partyType == null || partyType.isBlank() ? null : requirePartyType(partyType);
        LocalDate asOfDate = asOf != null ? asOf : LocalDate.now();

        List<PartyLine> lines = loadPartyLines(LocalDate.of(2000, 1, 1), asOfDate, type, partyId);
        List<AgeingRow> rows = PartySubLedgerMath.ageAll(lines, type, asOfDate);
        if (partyId != null && partyId > 0) {
            rows = rows.stream().filter(r -> partyId.equals(r.partyId())).toList();
        }

        List<PartyAgeingRow> out = new ArrayList<>();
        double t0 = 0;
        double t1 = 0;
        double t2 = 0;
        double t3 = 0;
        for (AgeingRow row : rows) {
            AgeingBuckets b = row.buckets();
            out.add(new PartyAgeingRow(
                    row.partyType(), row.partyId(),
                    b.bucket0to30(), b.bucket31to60(), b.bucket61to90(), b.bucket90Plus(), b.total()));
            t0 = PartySubLedgerMath.round2(t0 + b.bucket0to30());
            t1 = PartySubLedgerMath.round2(t1 + b.bucket31to60());
            t2 = PartySubLedgerMath.round2(t2 + b.bucket61to90());
            t3 = PartySubLedgerMath.round2(t3 + b.bucket90Plus());
        }
        double total = PartySubLedgerMath.round2(t0 + t1 + t2 + t3);
        return new PartyAgeingResponse(
                asOfDate, type, out, new PartyAgeingBuckets(t0, t1, t2, t3, total));
    }

    @Transactional(readOnly = true)
    public PartyReconcileResponse reconcile(LocalDate asOf) {
        requireAccess();
        LocalDate asOfDate = asOf != null ? asOf : LocalDate.now();
        Long tenantId = requireTenantId();
        String shopId = requireShopId();

        List<LedgerVoucher> vouchers = voucherRepository.search(
                tenantId, shopId, LocalDate.of(2000, 1, 1), asOfDate, "");
        List<PartyLine> partyLines = extractPartyLines(vouchers, null, null);

        double partyAr = PartySubLedgerMath.sumOutstanding(partyLines, PartyLineSupport.CUSTOMER, null);
        double partyAp = PartySubLedgerMath.sumOutstanding(partyLines, PartyLineSupport.SUPPLIER, null);

        Long debtorsId = accountId(tenantId, shopId, CODE_DEBTORS);
        Long creditorsId = accountId(tenantId, shopId, CODE_CREDITORS);
        double glAr = debtorsId == null ? 0 : controlNetAsset(vouchers, debtorsId);
        double glAp = creditorsId == null ? 0 : controlNetLiability(vouchers, creditorsId);

        return new PartyReconcileResponse(
                asOfDate,
                new ControlCompare(
                        CODE_DEBTORS,
                        PartyLineSupport.CUSTOMER,
                        glAr,
                        partyAr,
                        PartySubLedgerMath.round2(glAr - partyAr)),
                new ControlCompare(
                        CODE_CREDITORS,
                        PartyLineSupport.SUPPLIER,
                        glAp,
                        partyAp,
                        PartySubLedgerMath.round2(glAp - partyAp)));
    }

    private Long accountId(Long tenantId, String shopId, String code) {
        return accountRepository
                .findByTenantIdAndShopIdAndCode(tenantId, shopId, code)
                .map(LedgerAccount::getId)
                .orElse(null);
    }

    private static double controlNetAsset(List<LedgerVoucher> vouchers, Long accountId) {
        double net = 0;
        for (LedgerVoucher voucher : vouchers) {
            if (!isPosted(voucher)) {
                continue;
            }
            for (LedgerVoucherLine line : voucher.getLines()) {
                if (line.getAccountId() != null && line.getAccountId().equals(accountId)) {
                    net += safe(line.getDebit()) - safe(line.getCredit());
                }
            }
        }
        return PartySubLedgerMath.round2(net);
    }

    private static double controlNetLiability(List<LedgerVoucher> vouchers, Long accountId) {
        double net = 0;
        for (LedgerVoucher voucher : vouchers) {
            if (!isPosted(voucher)) {
                continue;
            }
            for (LedgerVoucherLine line : voucher.getLines()) {
                if (line.getAccountId() != null && line.getAccountId().equals(accountId)) {
                    net += safe(line.getCredit()) - safe(line.getDebit());
                }
            }
        }
        return PartySubLedgerMath.round2(net);
    }

    private List<PartyLine> loadPartyLines(
            LocalDate from, LocalDate to, String partyType, Long partyId) {
        Long tenantId = requireTenantId();
        String shopId = requireShopId();
        List<LedgerVoucher> vouchers = voucherRepository.search(tenantId, shopId, from, to, "");
        return extractPartyLines(vouchers, partyType, partyId);
    }

    private static List<PartyLine> extractPartyLines(
            List<LedgerVoucher> vouchers, String partyType, Long partyId) {
        List<PartyLine> lines = new ArrayList<>();
        for (LedgerVoucher voucher : vouchers) {
            if (!isPosted(voucher)) {
                continue;
            }
            for (LedgerVoucherLine line : voucher.getLines()) {
                if (line == null || line.getPartyId() == null || line.getPartyType() == null) {
                    continue;
                }
                String type = PartyLineSupport.normalize(line.getPartyType());
                if (type == null) {
                    continue;
                }
                if (partyType != null && !partyType.equals(type)) {
                    continue;
                }
                if (partyId != null && partyId > 0 && !partyId.equals(line.getPartyId())) {
                    continue;
                }
                String narr = line.getLineNarration();
                if (narr == null || narr.isBlank()) {
                    narr = voucher.getNarration();
                }
                lines.add(new PartyLine(
                        line.getId(),
                        voucher.getId(),
                        voucher.getVoucherNumber(),
                        voucher.getVoucherDate(),
                        voucher.getVoucherType(),
                        narr,
                        voucher.getSourceType(),
                        voucher.getSourceId(),
                        type,
                        line.getPartyId(),
                        safe(line.getDebit()),
                        safe(line.getCredit())));
            }
        }
        return lines;
    }

    private static boolean isPosted(LedgerVoucher voucher) {
        return voucher != null
                && "POSTED".equalsIgnoreCase(voucher.getStatus())
                && voucher.getLines() != null;
    }

    private static String requirePartyType(String partyType) {
        String type = PartyLineSupport.normalize(partyType);
        if (type == null) {
            throw new IllegalArgumentException("partyType must be CUSTOMER or SUPPLIER");
        }
        return type;
    }

    private static double safe(Double value) {
        return value == null ? 0.0 : value;
    }

    private Long requireTenantId() {
        Long tenantId = RequestIdFilter.getCurrentTenantId();
        if (tenantId == null) {
            throw new IllegalStateException("Missing tenant context");
        }
        return tenantId;
    }

    private String requireShopId() {
        String shopId = RequestIdFilter.getCurrentShopId();
        if (shopId == null || shopId.isBlank()) {
            throw new IllegalStateException("Missing shop context");
        }
        return shopId;
    }

    private void requireAccess() {
        String role = RequestIdFilter.getCurrentRole();
        if (role != null) {
            String r = role.trim().toUpperCase(Locale.ROOT);
            if ("SUPER_ADMIN".equals(r) || "SHOP_OWNER".equals(r) || "TRADE_ACCOUNTANT".equals(r)) {
                return;
            }
        }
        var perms = RequestIdFilter.getCurrentPermissions();
        if (perms.contains("MANAGE_ORDERS") || perms.contains("PROCUREMENT_FINANCE")
                || perms.contains("MANAGE_FINANCE")) {
            return;
        }
        throw new SecurityException("Forbidden: missing permission MANAGE_ORDERS");
    }
}
