package com.shopmanagement.ledgerservice.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Locale;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shopmanagement.ledgerservice.dto.OpeningBalanceRequest;
import com.shopmanagement.ledgerservice.dto.OpeningBalanceRequest.OpeningBalanceLine;
import com.shopmanagement.ledgerservice.dto.OpeningBalanceResponse;
import com.shopmanagement.ledgerservice.filter.RequestIdFilter;
import com.shopmanagement.ledgerservice.model.LedgerAccount;
import com.shopmanagement.ledgerservice.model.LedgerVoucher;
import com.shopmanagement.ledgerservice.model.LedgerVoucherLine;
import com.shopmanagement.ledgerservice.model.ShopFiscalYear;
import com.shopmanagement.ledgerservice.repository.LedgerAccountRepository;
import com.shopmanagement.ledgerservice.repository.LedgerVoucherRepository;
import com.shopmanagement.ledgerservice.repository.ShopFiscalYearRepository;

/**
 * Go-live opening balances: posts a dedicated balanced {@code OPENING} voucher and sets
 * {@code opening_transferred} on the fiscal year (without closing the year).
 * Idempotent by {@code source_type=OPENING_BALANCE} + fiscal year id.
 */
@Service
public class OpeningBalanceService {

    public static final String SOURCE_OPENING_BALANCE = "OPENING_BALANCE";
    public static final String VOUCHER_TYPE_OPENING = "OPENING";

    private final ShopFiscalYearRepository yearRepository;
    private final LedgerVoucherRepository voucherRepository;
    private final LedgerAccountRepository accountRepository;
    private final ChartOfAccountsService chartOfAccountsService;
    private final PeriodLockService periodLockService;
    private final FiscalYearService fiscalYearService;

    public OpeningBalanceService(
            ShopFiscalYearRepository yearRepository,
            LedgerVoucherRepository voucherRepository,
            LedgerAccountRepository accountRepository,
            ChartOfAccountsService chartOfAccountsService,
            PeriodLockService periodLockService,
            FiscalYearService fiscalYearService) {
        this.yearRepository = yearRepository;
        this.voucherRepository = voucherRepository;
        this.accountRepository = accountRepository;
        this.chartOfAccountsService = chartOfAccountsService;
        this.periodLockService = periodLockService;
        this.fiscalYearService = fiscalYearService;
    }

    @Transactional
    public OpeningBalanceResponse post(Long fiscalYearId, OpeningBalanceRequest request) {
        requireManage();
        ShopFiscalYear year = requireYear(fiscalYearId);
        if (year.isClosed()) {
            throw new IllegalArgumentException(
                    "Fiscal year " + year.getCode() + " is closed — cannot post opening balances");
        }

        var existing = voucherRepository.findDetailedBySource(
                year.getTenantId(), year.getShopId(), SOURCE_OPENING_BALANCE, year.getId());
        if (existing.isPresent()) {
            syncYearFromVoucher(year, existing.get());
            yearRepository.save(year);
            return toResponse(year, existing.get(), true);
        }

        if (request == null || request.getLines() == null || request.getLines().size() < 2) {
            throw new IllegalArgumentException(
                    "Opening balances require at least two lines that balance (debit = credit)");
        }

        LocalDate asOf = request.getAsOf() != null ? request.getAsOf() : year.getStartDate();
        if (asOf.isBefore(year.getStartDate()) || asOf.isAfter(year.getEndDate())) {
            throw new IllegalArgumentException(
                    "asOf must fall within fiscal year " + year.getCode()
                            + " (" + year.getStartDate() + "–" + year.getEndDate() + ")");
        }
        periodLockService.assertOpen(asOf);
        fiscalYearService.assertNotClosed(asOf);
        chartOfAccountsService.ensureSystemDefaults();

        LedgerVoucher voucher = new LedgerVoucher();
        voucher.setTenantId(year.getTenantId());
        voucher.setShopId(year.getShopId());
        voucher.setVoucherDate(asOf);
        voucher.setVoucherType(VOUCHER_TYPE_OPENING);
        voucher.setVoucherNumber(fiscalYearService.nextVoucherNumber(VOUCHER_TYPE_OPENING, asOf));
        voucher.setStatus("POSTED");
        voucher.setPostedAt(LocalDateTime.now());
        voucher.setSourceType(SOURCE_OPENING_BALANCE);
        voucher.setSourceId(year.getId());
        voucher.setNarration(trimToNull(request.getNarration()) != null
                ? trimToNull(request.getNarration())
                : "Opening balances go-live " + year.getCode());

        BigDecimal totalDebit = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalCredit = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        int lineNo = 1;
        for (OpeningBalanceLine lineReq : request.getLines()) {
            if (lineReq == null) {
                throw new IllegalArgumentException("Opening balance line cannot be null");
            }
            LedgerAccount account = resolveAccount(year.getTenantId(), year.getShopId(), lineReq);
            BigDecimal debit = nz(lineReq.getDebit());
            BigDecimal credit = nz(lineReq.getCredit());
            if (debit.signum() < 0 || credit.signum() < 0) {
                throw new IllegalArgumentException("Debit/credit cannot be negative");
            }
            if (debit.signum() > 0 && credit.signum() > 0) {
                throw new IllegalArgumentException("A line cannot have both debit and credit");
            }
            if (debit.signum() == 0 && credit.signum() == 0) {
                throw new IllegalArgumentException("A line must have debit or credit");
            }

            LedgerVoucherLine line = new LedgerVoucherLine();
            line.setAccountId(account.getId());
            // Voucher columns remain DOUBLE PRECISION until a future migration.
            line.setDebit(debit.doubleValue());
            line.setCredit(credit.doubleValue());
            line.setLineNarration(trimToNull(lineReq.getLineNarration()));
            line.setLineNo(lineNo++);
            PartyLineSupport.tag(line, lineReq.getPartyId(), lineReq.getPartyType());
            voucher.addLine(line);

            totalDebit = totalDebit.add(debit);
            totalCredit = totalCredit.add(credit);
        }

        totalDebit = totalDebit.setScale(2, RoundingMode.HALF_UP);
        totalCredit = totalCredit.setScale(2, RoundingMode.HALF_UP);
        if (totalDebit.compareTo(totalCredit) != 0) {
            throw new IllegalArgumentException(String.format(
                    Locale.ROOT,
                    "Opening balances not balanced: debit %s != credit %s",
                    totalDebit.toPlainString(),
                    totalCredit.toPlainString()));
        }

        voucher.setTotalDebit(totalDebit.doubleValue());
        voucher.setTotalCredit(totalCredit.doubleValue());
        LedgerVoucher saved = voucherRepository.save(voucher);

        year.setOpeningVoucherId(saved.getId());
        year.setOpeningTotalDebit(totalDebit);
        year.setOpeningTotalCredit(totalCredit);
        year.setOpeningPostedAt(saved.getPostedAt() != null ? saved.getPostedAt() : LocalDateTime.now());
        year.setOpeningTransferred(Boolean.TRUE);
        yearRepository.save(year);

        return toResponse(year, saved, false);
    }

    @Transactional(readOnly = true)
    public OpeningBalanceResponse get(Long fiscalYearId) {
        requireManage();
        ShopFiscalYear year = requireYear(fiscalYearId);
        if (year.getOpeningVoucherId() == null) {
            var existing = voucherRepository.findDetailedBySource(
                    year.getTenantId(), year.getShopId(), SOURCE_OPENING_BALANCE, year.getId());
            if (existing.isEmpty()) {
                throw new IllegalArgumentException(
                        "No opening balances posted for fiscal year " + year.getCode());
            }
            return toResponse(year, existing.get(), true);
        }
        LedgerVoucher voucher = voucherRepository
                .findDetailedByIdAndTenantIdAndShopId(
                        year.getOpeningVoucherId(), year.getTenantId(), year.getShopId())
                .orElseThrow(() -> new IllegalArgumentException(
                        "Opening voucher not found: " + year.getOpeningVoucherId()));
        return toResponse(year, voucher, true);
    }

    private void syncYearFromVoucher(ShopFiscalYear year, LedgerVoucher voucher) {
        year.setOpeningVoucherId(voucher.getId());
        year.setOpeningTotalDebit(BigDecimal.valueOf(safe(voucher.getTotalDebit()))
                .setScale(2, RoundingMode.HALF_UP));
        year.setOpeningTotalCredit(BigDecimal.valueOf(safe(voucher.getTotalCredit()))
                .setScale(2, RoundingMode.HALF_UP));
        year.setOpeningPostedAt(voucher.getPostedAt() != null ? voucher.getPostedAt() : LocalDateTime.now());
        year.setOpeningTransferred(Boolean.TRUE);
    }

    private LedgerAccount resolveAccount(Long tenantId, String shopId, OpeningBalanceLine lineReq) {
        if (lineReq.getAccountId() != null) {
            return accountRepository
                    .findByIdAndTenantIdAndShopId(lineReq.getAccountId(), tenantId, shopId)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Unknown account: " + lineReq.getAccountId()));
        }
        String code = lineReq.getAccountCode() == null ? "" : lineReq.getAccountCode().trim();
        if (code.isEmpty()) {
            throw new IllegalArgumentException("Each line requires accountId or accountCode");
        }
        return accountRepository
                .findByTenantIdAndShopIdAndCode(tenantId, shopId, code)
                .orElseThrow(() -> new IllegalArgumentException("Unknown account code: " + code));
    }

    private ShopFiscalYear requireYear(Long id) {
        if (id == null) {
            throw new IllegalArgumentException("fiscal year id is required");
        }
        return yearRepository
                .findByIdAndTenantIdAndShopId(id, requireTenantId(), requireShopId())
                .orElseThrow(() -> new IllegalArgumentException("Fiscal year not found: " + id));
    }

    private static OpeningBalanceResponse toResponse(
            ShopFiscalYear year, LedgerVoucher voucher, boolean alreadyPosted) {
        BigDecimal debit = year.getOpeningTotalDebit() != null
                ? year.getOpeningTotalDebit()
                : BigDecimal.valueOf(safe(voucher.getTotalDebit())).setScale(2, RoundingMode.HALF_UP);
        BigDecimal credit = year.getOpeningTotalCredit() != null
                ? year.getOpeningTotalCredit()
                : BigDecimal.valueOf(safe(voucher.getTotalCredit())).setScale(2, RoundingMode.HALF_UP);
        return new OpeningBalanceResponse(
                year.getId(),
                year.getCode(),
                Boolean.TRUE.equals(year.getOpeningTransferred()),
                voucher.getId(),
                voucher.getVoucherDate(),
                debit,
                credit,
                year.getOpeningPostedAt() != null ? year.getOpeningPostedAt() : voucher.getPostedAt(),
                alreadyPosted,
                voucher);
    }

    private static BigDecimal nz(BigDecimal value) {
        if (value == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private static double safe(Double value) {
        return value == null ? 0.0 : value;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String t = value.trim();
        return t.isEmpty() ? null : t;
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

    private void requireManage() {
        String role = RequestIdFilter.getCurrentRole();
        if ("SUPER_ADMIN".equals(role) || "SHOP_OWNER".equals(role) || "TRADE_ACCOUNTANT".equals(role)) {
            return;
        }
        var perms = RequestIdFilter.getCurrentPermissions();
        if (perms.contains("MANAGE_ORDERS")
                || perms.contains("MANAGE_FINANCE")
                || perms.contains("PROCUREMENT_FINANCE")) {
            return;
        }
        throw new SecurityException("Forbidden: missing permission to post opening balances");
    }
}
