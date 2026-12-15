package com.shopmanagement.ledgerservice.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shopmanagement.ledgerservice.dto.SalesReturnVoucherRequest;
import com.shopmanagement.ledgerservice.filter.RequestIdFilter;
import com.shopmanagement.ledgerservice.model.LedgerAccount;
import com.shopmanagement.ledgerservice.model.LedgerVoucher;
import com.shopmanagement.ledgerservice.model.LedgerVoucherLine;
import com.shopmanagement.ledgerservice.repository.LedgerAccountRepository;
import com.shopmanagement.ledgerservice.repository.LedgerVoucherRepository;

/**
 * Maps trade sales returns to posted credit-note journals:
 * Dr Sales (4000) + Dr Output GST; Cr Debtors (1100);
 * optional Dr Stock (1200) / Cr COGS (5300) when cogsAmount &gt; 0 (mirror of sale COGS).
 * When tax split is unknown, the tax portion posts to GST Payable 2100.
 * Idempotent by {@code source_type=SALES_RETURN} + sales return id.
 */
@Service
public class SalesReturnVoucherService {

    public static final String SOURCE_SALES_RETURN = "SALES_RETURN";
    public static final String CODE_DEBTORS = "1100";
    public static final String CODE_STOCK = "1200";
    public static final String CODE_SALES = "4000";
    public static final String CODE_COGS = "5300";

    private final LedgerVoucherRepository voucherRepository;
    private final LedgerAccountRepository accountRepository;
    private final ChartOfAccountsService chartOfAccountsService;
    private final PeriodLockService periodLockService;

    public SalesReturnVoucherService(
            LedgerVoucherRepository voucherRepository,
            LedgerAccountRepository accountRepository,
            ChartOfAccountsService chartOfAccountsService,
            PeriodLockService periodLockService) {
        this.voucherRepository = voucherRepository;
        this.accountRepository = accountRepository;
        this.chartOfAccountsService = chartOfAccountsService;
        this.periodLockService = periodLockService;
    }

    @Transactional
    public LedgerVoucher postFromSalesReturn(SalesReturnVoucherRequest request) {
        requireManageOrders();
        if (request == null || request.getSalesReturnId() == null) {
            throw new IllegalArgumentException("salesReturnId is required");
        }
        Long tenantId = requireTenantId();
        String shopId = requireShopId();

        Optional<LedgerVoucher> existing = voucherRepository.findDetailedBySource(
                tenantId, shopId, SOURCE_SALES_RETURN, request.getSalesReturnId());
        if (existing.isPresent()) {
            return existing.get();
        }

        double total = round2(safe(request.getTotalAmount()));
        if (total <= 0) {
            throw new IllegalArgumentException("Return total must be greater than zero");
        }
        double cogs = round2(Math.max(0, safe(request.getCogsAmount())));

        LocalDate voucherDate = request.getReturnDate() != null ? request.getReturnDate() : LocalDate.now();
        periodLockService.assertOpen(voucherDate);

        chartOfAccountsService.seedDefaults();
        LedgerAccount debtors = requireAccount(tenantId, shopId, CODE_DEBTORS);
        LedgerAccount sales = requireAccount(tenantId, shopId, CODE_SALES);
        LedgerAccount stock = cogs > 0.009 ? requireAccount(tenantId, shopId, CODE_STOCK) : null;
        LedgerAccount cogsAccount = cogs > 0.009 ? requireAccount(tenantId, shopId, CODE_COGS) : null;

        LedgerVoucher voucher = new LedgerVoucher();
        voucher.setTenantId(tenantId);
        voucher.setShopId(shopId);
        voucher.setBranchId(TrialBalanceMath.normalize(request.getBranchId()));
        voucher.setVoucherNumber("CN-" + request.getSalesReturnId());
        voucher.setVoucherDate(voucherDate);
        voucher.setVoucherType("CREDIT_NOTE");
        voucher.setStatus("POSTED");
        voucher.setPostedAt(LocalDateTime.now());
        voucher.setSourceType(SOURCE_SALES_RETURN);
        voucher.setSourceId(request.getSalesReturnId());
        String cn = request.getCreditNoteNumber() != null && !request.getCreditNoteNumber().isBlank()
                ? request.getCreditNoteNumber().trim()
                : (request.getReturnNumber() != null ? request.getReturnNumber() : String.valueOf(request.getSalesReturnId()));
        voucher.setNarration(
                request.getNarration() != null && !request.getNarration().isBlank()
                        ? request.getNarration().trim()
                        : "Sales return credit note " + cn);

        GstSplit gst = GstSplit.of(
                request.getTaxAmount(), request.getCgstAmount(), request.getSgstAmount(), request.getIgstAmount())
                .cappedTo(total);
        double salesDebit = round2(total - gst.total);

        int lineNo = 1;
        if (salesDebit > 0.009) {
            voucher.addLine(line(sales.getId(), salesDebit, 0, "Sales return " + cn, lineNo++));
        }
        lineNo = GstLedgerCodes.debitOutput(
                voucher, code -> requireAccount(tenantId, shopId, code), gst, cn, lineNo);
        LedgerVoucherLine arReverse = line(debtors.getId(), 0, total, "AR reverse " + cn, lineNo++);
        PartyLineSupport.tagCustomer(arReverse, request.getCustomerId());
        voucher.addLine(arReverse);
        if (cogs > 0.009 && stock != null && cogsAccount != null) {
            voucher.addLine(line(stock.getId(), cogs, 0, "Stock restore " + cn, lineNo++));
            voucher.addLine(line(cogsAccount.getId(), 0, cogs, "COGS reverse " + cn, lineNo++));
        }
        double totalDebit = round2(total + cogs);
        double totalCredit = round2(total + cogs);
        voucher.setTotalDebit(totalDebit);
        voucher.setTotalCredit(totalCredit);
        if (!VoucherService.isBalanced(voucher.getTotalDebit(), voucher.getTotalCredit())) {
            throw new IllegalArgumentException(String.format(
                    Locale.ROOT,
                    "Sales return voucher not balanced: debit %.2f credit %.2f",
                    voucher.getTotalDebit(),
                    voucher.getTotalCredit()));
        }
        LedgerVoucher saved = voucherRepository.save(voucher);
        return voucherRepository
                .findDetailedByIdAndTenantIdAndShopId(saved.getId(), tenantId, shopId)
                .orElse(saved);
    }

    private LedgerAccount requireAccount(Long tenantId, String shopId, String code) {
        return accountRepository
                .findByTenantIdAndShopIdAndCode(tenantId, shopId, code)
                .orElseThrow(() -> new IllegalArgumentException("Missing ledger account code " + code + " — seed defaults first"));
    }

    private static LedgerVoucherLine line(Long accountId, double debit, double credit, String narration, int lineNo) {
        LedgerVoucherLine line = new LedgerVoucherLine();
        line.setAccountId(accountId);
        line.setDebit(round2(debit));
        line.setCredit(round2(credit));
        line.setLineNarration(narration);
        line.setLineNo(lineNo);
        return line;
    }

    private static double safe(Double value) {
        return value == null ? 0.0 : value;
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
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

    private void requireManageOrders() {
        String role = RequestIdFilter.getCurrentRole();
        if ("SUPER_ADMIN".equals(role) || "SHOP_OWNER".equals(role)) {
            return;
        }
        if (!RequestIdFilter.getCurrentPermissions().contains("MANAGE_ORDERS")) {
            throw new SecurityException("Forbidden: missing permission MANAGE_ORDERS");
        }
    }
}
