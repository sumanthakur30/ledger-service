package com.shopmanagement.ledgerservice.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shopmanagement.ledgerservice.config.ExpenseModuleProperties;
import com.shopmanagement.ledgerservice.dto.ExpenseEntryRequest;
import com.shopmanagement.ledgerservice.model.ExpenseCategory;
import com.shopmanagement.ledgerservice.model.ExpenseEntry;
import com.shopmanagement.ledgerservice.model.LedgerAccount;
import com.shopmanagement.ledgerservice.model.LedgerVoucher;
import com.shopmanagement.ledgerservice.repository.ExpenseCategoryRepository;
import com.shopmanagement.ledgerservice.repository.ExpenseEntryRepository;
import com.shopmanagement.ledgerservice.repository.LedgerAccountRepository;
import com.shopmanagement.ledgerservice.repository.LedgerVoucherRepository;

/**
 * Expense entries → balanced PAYMENT/JOURNAL vouchers (source_type EXPENSE_ENTRY).
 * Posted edits reverse the current voucher and post a replacement; voids reverse, they do not delete.
 */
@Service
public class ExpenseEntryService {

    public static final String SOURCE_EXPENSE = "EXPENSE_ENTRY";
    public static final String SOURCE_EXPENSE_VOID = "EXPENSE_VOID";
    public static final String SOURCE_EXPENSE_REVISE = "EXPENSE_REVISE";
    public static final String SOURCE_EXPENSE_REPOST = "EXPENSE_REPOST";
    public static final String CODE_CASH = "1000";
    public static final String CODE_BANK = "1010";
    public static final String CODE_CREDITORS = "2000";

    private static final Set<String> EDITABLE = Set.of("DRAFT", "PENDING_APPROVAL", "APPROVED");
    private static final Set<String> POSTABLE = Set.of("DRAFT", "APPROVED", "PENDING_APPROVAL");

    private final ExpenseEntryRepository entryRepository;
    private final ExpenseCategoryRepository categoryRepository;
    private final LedgerAccountRepository accountRepository;
    private final LedgerVoucherRepository voucherRepository;
    private final ChartOfAccountsService chartOfAccountsService;
    private final PeriodLockService periodLockService;
    private final ExpenseModuleProperties properties;
    private final CashClosingGuard cashClosingGuard;
    private final CashbookAuditService auditService;

    public ExpenseEntryService(
            ExpenseEntryRepository entryRepository,
            ExpenseCategoryRepository categoryRepository,
            LedgerAccountRepository accountRepository,
            LedgerVoucherRepository voucherRepository,
            ChartOfAccountsService chartOfAccountsService,
            PeriodLockService periodLockService,
            ExpenseModuleProperties properties,
            CashClosingGuard cashClosingGuard,
            CashbookAuditService auditService) {
        this.entryRepository = entryRepository;
        this.categoryRepository = categoryRepository;
        this.accountRepository = accountRepository;
        this.voucherRepository = voucherRepository;
        this.chartOfAccountsService = chartOfAccountsService;
        this.periodLockService = periodLockService;
        this.properties = properties;
        this.cashClosingGuard = cashClosingGuard;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<ExpenseEntry> list(LocalDate from, LocalDate to, String status, Long categoryId) {
        assertEnabled();
        FinanceAccess.requireFinanceAccess();
        LocalDate fromDate = from != null ? from : LocalDate.now().withDayOfMonth(1);
        LocalDate toDate = to != null ? to : LocalDate.now();
        String statusFilter = blank(status) ? "" : status.trim().toUpperCase(Locale.ROOT);
        return entryRepository.search(
                FinanceAccess.requireTenantId(),
                FinanceAccess.requireShopId(),
                fromDate,
                toDate,
                statusFilter,
                categoryId);
    }

    @Transactional(readOnly = true)
    public ExpenseEntry get(Long id) {
        assertEnabled();
        FinanceAccess.requireFinanceAccess();
        return entryRepository
                .findByIdAndTenantIdAndShopId(id, FinanceAccess.requireTenantId(), FinanceAccess.requireShopId())
                .orElseThrow(() -> new IllegalArgumentException("Expense not found: " + id));
    }

    @Transactional
    public ExpenseEntry create(ExpenseEntryRequest request) {
        assertEnabled();
        FinanceAccess.requireFinanceAccess();
        Long tenantId = FinanceAccess.requireTenantId();
        String shopId = FinanceAccess.requireShopId();
        validateRequest(request, tenantId, shopId);
        LocalDate date = request.getEntryDate() != null ? request.getEntryDate() : LocalDate.now();
        cashClosingGuard.assertOpen(date);

        ExpenseEntry entry = new ExpenseEntry();
        entry.setTenantId(tenantId);
        entry.setShopId(shopId);
        entry.setBranchShopId(shopId);
        applyRequest(entry, request);
        entry.setStatus("DRAFT");
        entry.setSourceType(SOURCE_EXPENSE);
        entry.setRequestedBy(FinanceAccess.currentUsername());
        ExpenseEntry saved = entryRepository.save(entry);
        auditService.record("EXPENSE", saved.getId(), "CREATE", null, snapshot(saved), null);
        return saved;
    }

    @Transactional
    public ExpenseEntry update(Long id, ExpenseEntryRequest request) {
        assertEnabled();
        FinanceAccess.requireFinanceAccess();
        ExpenseEntry entry = get(id);
        String status = normalize(entry.getStatus());
        if ("VOID".equals(status)) {
            throw new IllegalArgumentException("Voided expenses cannot be edited");
        }
        Long tenantId = FinanceAccess.requireTenantId();
        String shopId = FinanceAccess.requireShopId();
        validateRequest(request, tenantId, shopId);
        Map<String, Object> before = snapshot(entry);

        if ("POSTED".equals(status)) {
            return revisePosted(entry, request, tenantId, shopId, before);
        }
        if (!EDITABLE.contains(status)) {
            throw new IllegalArgumentException("Only DRAFT/PENDING/APPROVED/POSTED expenses can be edited");
        }
        LocalDate newDate = request.getEntryDate() != null ? request.getEntryDate() : LocalDate.now();
        cashClosingGuard.assertOpen(entry.getEntryDate());
        cashClosingGuard.assertOpen(newDate);
        applyRequest(entry, request);
        ExpenseEntry saved = entryRepository.save(entry);
        auditService.record("EXPENSE", saved.getId(), "EDIT", before, snapshot(saved), null);
        return saved;
    }

    /** Optional workflow hook — not required for MVP post-by-finance-role. */
    @Transactional
    public ExpenseEntry submit(Long id) {
        assertEnabled();
        FinanceAccess.requireFinanceAccess();
        ExpenseEntry entry = get(id);
        if (!"DRAFT".equalsIgnoreCase(entry.getStatus())) {
            throw new IllegalArgumentException("Only DRAFT expenses can be submitted");
        }
        entry.setStatus("PENDING_APPROVAL");
        return entryRepository.save(entry);
    }

    @Transactional
    public ExpenseEntry approve(Long id) {
        assertEnabled();
        FinanceAccess.requireFinanceAccess();
        ExpenseEntry entry = get(id);
        String status = normalize(entry.getStatus());
        if (!"PENDING_APPROVAL".equals(status) && !"DRAFT".equals(status)) {
            throw new IllegalArgumentException("Only DRAFT or PENDING_APPROVAL expenses can be approved");
        }
        entry.setStatus("APPROVED");
        entry.setApprovedBy(FinanceAccess.currentUsername());
        entry.setApprovedAt(LocalDateTime.now());
        return entryRepository.save(entry);
    }

    @Transactional
    public ExpenseEntry post(Long id) {
        assertEnabled();
        FinanceAccess.requireFinanceAccess();
        Long tenantId = FinanceAccess.requireTenantId();
        String shopId = FinanceAccess.requireShopId();
        ExpenseEntry entry = get(id);
        if ("POSTED".equalsIgnoreCase(entry.getStatus())) {
            return entry;
        }
        if ("VOID".equalsIgnoreCase(entry.getStatus())) {
            throw new IllegalArgumentException("Cannot post a voided expense");
        }
        if (!POSTABLE.contains(normalize(entry.getStatus()))) {
            throw new IllegalArgumentException("Expense status does not allow posting: " + entry.getStatus());
        }

        Optional<LedgerVoucher> existing = voucherRepository.findDetailedBySource(
                tenantId, shopId, SOURCE_EXPENSE, entry.getId());
        if (existing.isPresent()) {
            entry.setVoucherId(existing.get().getId());
            entry.setStatus("POSTED");
            return entryRepository.save(entry);
        }

        periodLockService.assertOpen(entry.getEntryDate());
        cashClosingGuard.assertOpen(entry.getEntryDate());
        LedgerVoucher savedVoucher = postVoucher(entry, tenantId, shopId, SOURCE_EXPENSE, "EXP-" + entry.getId());
        entry.setVoucherId(savedVoucher.getId());
        entry.setStatus("POSTED");
        ExpenseEntry saved = entryRepository.save(entry);
        auditService.record("EXPENSE", saved.getId(), "POST", null, snapshot(saved), null);
        return saved;
    }

    @Transactional
    public ExpenseEntry voidEntry(Long id) {
        return voidEntry(id, null);
    }

    @Transactional
    public ExpenseEntry voidEntry(Long id, String reason) {
        assertEnabled();
        FinanceAccess.requireFinanceAccess();
        Long tenantId = FinanceAccess.requireTenantId();
        String shopId = FinanceAccess.requireShopId();
        ExpenseEntry entry = get(id);
        if ("VOID".equalsIgnoreCase(entry.getStatus())) {
            return entry;
        }
        Map<String, Object> before = snapshot(entry);
        cashClosingGuard.assertOpen(entry.getEntryDate());
        if (!"POSTED".equalsIgnoreCase(entry.getStatus())) {
            entry.setStatus("VOID");
            entry.setVoidReason(trimToNull(reason));
            ExpenseEntry saved = entryRepository.save(entry);
            auditService.record("EXPENSE", saved.getId(), "VOID", before, snapshot(saved), reason);
            return saved;
        }

        LedgerVoucher original = voucherRepository
                .findDetailedByIdAndTenantIdAndShopId(entry.getVoucherId(), tenantId, shopId)
                .orElseThrow(() -> new IllegalArgumentException("Posted voucher not found for expense"));
        CashbookPostingSupport.assertNotReconciled(original);
        periodLockService.assertOpen(LocalDate.now());
        periodLockService.assertOpen(entry.getEntryDate());

        Optional<LedgerVoucher> existingVoid = voucherRepository.findDetailedBySource(
                tenantId, shopId, SOURCE_EXPENSE_VOID, entry.getId());
        if (existingVoid.isEmpty()) {
            voucherRepository.save(CashbookPostingSupport.reverse(
                    original,
                    tenantId,
                    shopId,
                    CashbookPostingSupport.uniqueNumber("EXP-VOID-", entry.getId()),
                    SOURCE_EXPENSE_VOID,
                    entry.getId(),
                    "Void expense #" + entry.getId() + " (reverses " + original.getVoucherNumber() + ")"));
        }
        entry.setStatus("VOID");
        entry.setVoidReason(trimToNull(reason));
        ExpenseEntry saved = entryRepository.save(entry);
        auditService.record("EXPENSE", saved.getId(), "VOID", before, snapshot(saved), reason);
        return saved;
    }

    private ExpenseEntry revisePosted(
            ExpenseEntry entry, ExpenseEntryRequest request, Long tenantId, String shopId, Map<String, Object> before) {
        LocalDate newDate = request.getEntryDate() != null ? request.getEntryDate() : LocalDate.now();
        cashClosingGuard.assertOpen(entry.getEntryDate());
        cashClosingGuard.assertOpen(newDate);
        periodLockService.assertOpen(entry.getEntryDate());
        periodLockService.assertOpen(newDate);
        LedgerVoucher original = voucherRepository
                .findDetailedByIdAndTenantIdAndShopId(entry.getVoucherId(), tenantId, shopId)
                .orElseThrow(() -> new IllegalArgumentException("Posted voucher not found for expense"));
        CashbookPostingSupport.assertNotReconciled(original);
        voucherRepository.save(CashbookPostingSupport.reverse(
                original,
                tenantId,
                shopId,
                CashbookPostingSupport.uniqueNumber("EXP-REV-", entry.getId()),
                SOURCE_EXPENSE_REVISE,
                entry.getId(),
                "Revise expense #" + entry.getId() + " (reverses " + original.getVoucherNumber() + ")"));
        applyRequest(entry, request);
        LedgerVoucher reposted = postVoucher(
                entry,
                tenantId,
                shopId,
                SOURCE_EXPENSE_REPOST,
                CashbookPostingSupport.uniqueNumber("EXP-", entry.getId()));
        entry.setVoucherId(reposted.getId());
        entry.setStatus("POSTED");
        ExpenseEntry saved = entryRepository.save(entry);
        auditService.record("EXPENSE", saved.getId(), "EDIT", before, snapshot(saved), "Posted reverse and repost");
        return saved;
    }

    private LedgerVoucher postVoucher(
            ExpenseEntry entry, Long tenantId, String shopId, String sourceType, String voucherNumber) {
        chartOfAccountsService.seedDefaults();
        ExpenseCategory category = categoryRepository
                .findByIdAndTenantIdAndShopId(entry.getCategoryId(), tenantId, shopId)
                .orElseThrow(() -> new IllegalArgumentException("Category not found: " + entry.getCategoryId()));
        LedgerAccount expenseAccount = accountRepository
                .findByIdAndTenantIdAndShopId(category.getLedgerAccountId(), tenantId, shopId)
                .orElseThrow(() -> new IllegalArgumentException("Expense ledger account missing"));

        double amount = CashbookPostingSupport.round2(entry.getAmount().add(nz(entry.getTaxAmount())).doubleValue());
        if (amount <= 0) {
            throw new IllegalArgumentException("Expense amount must be greater than zero");
        }

        String mode = normalize(entry.getPaymentMode());
        String creditCode = CashbookPaymentModes.expenseCreditAccount(mode, entry.getCashAccountCode());
        LedgerAccount creditAccount = requireAccount(tenantId, shopId, creditCode);
        String voucherType = CashbookPaymentModes.isCreditExpense(mode) ? "JOURNAL" : "PAYMENT";

        LedgerVoucher voucher = new LedgerVoucher();
        voucher.setTenantId(tenantId);
        voucher.setShopId(shopId);
        voucher.setBranchId(TrialBalanceMath.normalize(entry.getBranchId()));
        voucher.setVoucherNumber(voucherNumber);
        voucher.setVoucherDate(entry.getEntryDate());
        voucher.setVoucherType(voucherType);
        voucher.setStatus("POSTED");
        voucher.setPostedAt(LocalDateTime.now());
        voucher.setSourceType(sourceType);
        voucher.setSourceId(entry.getId());
        String narr = !blank(entry.getNarration())
                ? entry.getNarration()
                : "Expense " + category.getName()
                        + (blank(entry.getVendorName()) ? "" : " — " + entry.getVendorName());
        voucher.setNarration(narr);
        voucher.addLine(CashbookPostingSupport.line(expenseAccount.getId(), amount, 0, category.getCode(), 1));
        voucher.addLine(CashbookPostingSupport.line(creditAccount.getId(), 0, amount, mode + " " + creditCode, 2));
        voucher.setTotalDebit(amount);
        voucher.setTotalCredit(amount);
        if (!VoucherService.isBalanced(voucher.getTotalDebit(), voucher.getTotalCredit())) {
            throw new IllegalArgumentException("Expense voucher not balanced");
        }
        return voucherRepository.save(voucher);
    }

    private void validateRequest(ExpenseEntryRequest request, Long tenantId, String shopId) {
        if (request == null || request.getCategoryId() == null || request.getAmount() == null
                || blank(request.getPaymentMode())) {
            throw new IllegalArgumentException("categoryId, amount and paymentMode are required");
        }
        if (request.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("amount must be greater than zero");
        }
        if (request.getEntryDate() != null && request.getEntryDate().isAfter(LocalDate.now().plusDays(1))) {
            throw new IllegalArgumentException("Expense date cannot be in the future");
        }
        categoryRepository
                .findByIdAndTenantIdAndShopId(request.getCategoryId(), tenantId, shopId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown category: " + request.getCategoryId()));
        String mode = CashbookPaymentModes.normalize(request.getPaymentMode());
        if (!CashbookPaymentModes.EXPENSE.contains(mode)) {
            throw new IllegalArgumentException("Unsupported paymentMode: " + request.getPaymentMode());
        }
        if (CashbookPaymentModes.isCheque(mode) && blank(request.getChequeNo())) {
            throw new IllegalArgumentException("Cheque number is required for cheque payments");
        }
    }

    private void applyRequest(ExpenseEntry entry, ExpenseEntryRequest request) {
        entry.setEntryDate(request.getEntryDate() != null ? request.getEntryDate() : LocalDate.now());
        entry.setCategoryId(request.getCategoryId());
        entry.setAmount(request.getAmount().setScale(2, RoundingMode.HALF_UP));
        entry.setTaxAmount(request.getTaxAmount() != null
                ? request.getTaxAmount().setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO);
        entry.setCurrency(blank(request.getCurrency()) ? "INR" : request.getCurrency().trim().toUpperCase(Locale.ROOT));
        entry.setPaymentMode(CashbookPaymentModes.normalize(request.getPaymentMode()));
        entry.setCashAccountCode(trimToNull(request.getCashAccountCode()));
        entry.setVendorName(trimToNull(request.getVendorName()));
        entry.setNarration(trimToNull(request.getNarration()));
        entry.setAttachmentUri(trimToNull(request.getAttachmentUri()));
        entry.setBranchId(TrialBalanceMath.normalize(request.getBranchId()));
        entry.setSubcategory(trimToNull(request.getSubcategory()));
        entry.setReferenceNo(trimToNull(request.getReferenceNo()));
        entry.setBillNo(trimToNull(request.getBillNo()));
        entry.setNotes(trimToNull(request.getNotes()));
        entry.setChequeNo(trimToNull(request.getChequeNo()));
        entry.setChequeDate(request.getChequeDate());
    }

    private LedgerAccount requireAccount(Long tenantId, String shopId, String code) {
        return accountRepository
                .findByTenantIdAndShopIdAndCode(tenantId, shopId, code)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Missing ledger account code " + code + " — seed defaults first"));
    }

    private void assertEnabled() {
        if (!properties.isEnabled()) {
            throw new IllegalStateException("Expense module is disabled (ledger.expense-module.enabled=false)");
        }
    }

    static Map<String, Object> snapshot(ExpenseEntry entry) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", entry.getId());
        map.put("entryDate", entry.getEntryDate());
        map.put("categoryId", entry.getCategoryId());
        map.put("amount", entry.getAmount());
        map.put("paymentMode", entry.getPaymentMode());
        map.put("vendorName", entry.getVendorName());
        map.put("narration", entry.getNarration());
        map.put("status", entry.getStatus());
        map.put("voucherId", entry.getVoucherId());
        map.put("subcategory", entry.getSubcategory());
        map.put("referenceNo", entry.getReferenceNo());
        map.put("billNo", entry.getBillNo());
        map.put("chequeNo", entry.getChequeNo());
        return map;
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String t = value.trim();
        return t.isEmpty() ? null : t;
    }
}
