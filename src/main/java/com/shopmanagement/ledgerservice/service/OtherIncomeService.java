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
import com.shopmanagement.ledgerservice.dto.OtherIncomeRequest;
import com.shopmanagement.ledgerservice.model.IncomeType;
import com.shopmanagement.ledgerservice.model.LedgerAccount;
import com.shopmanagement.ledgerservice.model.LedgerVoucher;
import com.shopmanagement.ledgerservice.model.OtherIncomeEntry;
import com.shopmanagement.ledgerservice.repository.IncomeTypeRepository;
import com.shopmanagement.ledgerservice.repository.LedgerAccountRepository;
import com.shopmanagement.ledgerservice.repository.LedgerVoucherRepository;
import com.shopmanagement.ledgerservice.repository.OtherIncomeEntryRepository;

/** Other income entries → RECEIPT/JOURNAL vouchers (source_type OTHER_INCOME). */
@Service
public class OtherIncomeService {

    public static final String SOURCE_OTHER_INCOME = "OTHER_INCOME";
    public static final String SOURCE_OTHER_INCOME_VOID = "OTHER_INCOME_VOID";
    public static final String SOURCE_OTHER_INCOME_REVISE = "OTHER_INCOME_REVISE";
    public static final String SOURCE_OTHER_INCOME_REPOST = "OTHER_INCOME_REPOST";
    public static final String CODE_CASH = "1000";
    public static final String CODE_BANK = "1010";
    public static final String CODE_DEBTORS = "1100";

    private static final Set<String> EDITABLE = Set.of("DRAFT", "PENDING_APPROVAL", "APPROVED");
    private static final Set<String> POSTABLE = Set.of("DRAFT", "APPROVED", "PENDING_APPROVAL");
    private static final Set<String> SALES_TYPES = Set.of("SALES", "POS", "INVOICE");

    private final OtherIncomeEntryRepository entryRepository;
    private final IncomeTypeRepository incomeTypeRepository;
    private final LedgerAccountRepository accountRepository;
    private final LedgerVoucherRepository voucherRepository;
    private final ChartOfAccountsService chartOfAccountsService;
    private final PeriodLockService periodLockService;
    private final ExpenseModuleProperties properties;
    private final CashClosingGuard cashClosingGuard;
    private final CashbookAuditService auditService;

    public OtherIncomeService(
            OtherIncomeEntryRepository entryRepository,
            IncomeTypeRepository incomeTypeRepository,
            LedgerAccountRepository accountRepository,
            LedgerVoucherRepository voucherRepository,
            ChartOfAccountsService chartOfAccountsService,
            PeriodLockService periodLockService,
            ExpenseModuleProperties properties,
            CashClosingGuard cashClosingGuard,
            CashbookAuditService auditService) {
        this.entryRepository = entryRepository;
        this.incomeTypeRepository = incomeTypeRepository;
        this.accountRepository = accountRepository;
        this.voucherRepository = voucherRepository;
        this.chartOfAccountsService = chartOfAccountsService;
        this.periodLockService = periodLockService;
        this.properties = properties;
        this.cashClosingGuard = cashClosingGuard;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<OtherIncomeEntry> list(LocalDate from, LocalDate to, String status) {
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
                statusFilter);
    }

    @Transactional(readOnly = true)
    public OtherIncomeEntry get(Long id) {
        assertEnabled();
        FinanceAccess.requireFinanceAccess();
        return entryRepository
                .findByIdAndTenantIdAndShopId(id, FinanceAccess.requireTenantId(), FinanceAccess.requireShopId())
                .orElseThrow(() -> new IllegalArgumentException("Other income not found: " + id));
    }

    @Transactional
    public OtherIncomeEntry create(OtherIncomeRequest request) {
        assertEnabled();
        FinanceAccess.requireFinanceAccess();
        Long tenantId = FinanceAccess.requireTenantId();
        String shopId = FinanceAccess.requireShopId();
        IncomeType type = validateAndResolveType(request, tenantId, shopId);
        LocalDate date = request.getEntryDate() != null ? request.getEntryDate() : LocalDate.now();
        cashClosingGuard.assertOpen(date);

        OtherIncomeEntry entry = new OtherIncomeEntry();
        entry.setTenantId(tenantId);
        entry.setShopId(shopId);
        entry.setBranchShopId(shopId);
        applyRequest(entry, request, type);
        entry.setStatus("DRAFT");
        entry.setSourceType(SOURCE_OTHER_INCOME);
        OtherIncomeEntry saved = entryRepository.save(entry);
        auditService.record("OTHER_INCOME", saved.getId(), "CREATE", null, snapshot(saved), null);
        return saved;
    }

    @Transactional
    public OtherIncomeEntry update(Long id, OtherIncomeRequest request) {
        assertEnabled();
        FinanceAccess.requireFinanceAccess();
        OtherIncomeEntry entry = get(id);
        String status = normalize(entry.getStatus());
        if ("VOID".equals(status)) {
            throw new IllegalArgumentException("Voided other income cannot be edited");
        }
        Long tenantId = FinanceAccess.requireTenantId();
        String shopId = FinanceAccess.requireShopId();
        IncomeType type = validateAndResolveType(request, tenantId, shopId);
        Map<String, Object> before = snapshot(entry);
        if ("POSTED".equals(status)) {
            return revisePosted(entry, request, type, tenantId, shopId, before);
        }
        if (!EDITABLE.contains(status)) {
            throw new IllegalArgumentException("Only DRAFT/PENDING/APPROVED/POSTED other income can be edited");
        }
        LocalDate newDate = request.getEntryDate() != null ? request.getEntryDate() : LocalDate.now();
        cashClosingGuard.assertOpen(entry.getEntryDate());
        cashClosingGuard.assertOpen(newDate);
        applyRequest(entry, request, type);
        OtherIncomeEntry saved = entryRepository.save(entry);
        auditService.record("OTHER_INCOME", saved.getId(), "EDIT", before, snapshot(saved), null);
        return saved;
    }

    @Transactional
    public OtherIncomeEntry post(Long id) {
        assertEnabled();
        FinanceAccess.requireFinanceAccess();
        Long tenantId = FinanceAccess.requireTenantId();
        String shopId = FinanceAccess.requireShopId();
        OtherIncomeEntry entry = get(id);
        if ("POSTED".equalsIgnoreCase(entry.getStatus())) {
            return entry;
        }
        if ("VOID".equalsIgnoreCase(entry.getStatus())) {
            throw new IllegalArgumentException("Cannot post a voided other income entry");
        }
        if (!POSTABLE.contains(normalize(entry.getStatus()))) {
            throw new IllegalArgumentException("Status does not allow posting: " + entry.getStatus());
        }

        Optional<LedgerVoucher> existing = voucherRepository.findDetailedBySource(
                tenantId, shopId, SOURCE_OTHER_INCOME, entry.getId());
        if (existing.isPresent()) {
            entry.setVoucherId(existing.get().getId());
            entry.setStatus("POSTED");
            return entryRepository.save(entry);
        }

        periodLockService.assertOpen(entry.getEntryDate());
        cashClosingGuard.assertOpen(entry.getEntryDate());
        LedgerVoucher savedVoucher = postVoucher(entry, tenantId, shopId, SOURCE_OTHER_INCOME, "OI-" + entry.getId());
        entry.setVoucherId(savedVoucher.getId());
        entry.setStatus("POSTED");
        OtherIncomeEntry saved = entryRepository.save(entry);
        auditService.record("OTHER_INCOME", saved.getId(), "POST", null, snapshot(saved), null);
        return saved;
    }

    @Transactional
    public OtherIncomeEntry voidEntry(Long id) {
        return voidEntry(id, null);
    }

    @Transactional
    public OtherIncomeEntry voidEntry(Long id, String reason) {
        assertEnabled();
        FinanceAccess.requireFinanceAccess();
        Long tenantId = FinanceAccess.requireTenantId();
        String shopId = FinanceAccess.requireShopId();
        OtherIncomeEntry entry = get(id);
        if ("VOID".equalsIgnoreCase(entry.getStatus())) {
            return entry;
        }
        Map<String, Object> before = snapshot(entry);
        cashClosingGuard.assertOpen(entry.getEntryDate());
        if (!"POSTED".equalsIgnoreCase(entry.getStatus())) {
            entry.setStatus("VOID");
            entry.setVoidReason(trimToNull(reason));
            OtherIncomeEntry saved = entryRepository.save(entry);
            auditService.record("OTHER_INCOME", saved.getId(), "VOID", before, snapshot(saved), reason);
            return saved;
        }

        LedgerVoucher original = voucherRepository
                .findDetailedByIdAndTenantIdAndShopId(entry.getVoucherId(), tenantId, shopId)
                .orElseThrow(() -> new IllegalArgumentException("Posted voucher not found"));
        CashbookPostingSupport.assertNotReconciled(original);
        periodLockService.assertOpen(LocalDate.now());
        periodLockService.assertOpen(entry.getEntryDate());

        Optional<LedgerVoucher> existingVoid = voucherRepository.findDetailedBySource(
                tenantId, shopId, SOURCE_OTHER_INCOME_VOID, entry.getId());
        if (existingVoid.isEmpty()) {
            voucherRepository.save(CashbookPostingSupport.reverse(
                    original,
                    tenantId,
                    shopId,
                    CashbookPostingSupport.uniqueNumber("OI-VOID-", entry.getId()),
                    SOURCE_OTHER_INCOME_VOID,
                    entry.getId(),
                    "Void other income #" + entry.getId() + " (reverses " + original.getVoucherNumber() + ")"));
        }
        entry.setStatus("VOID");
        entry.setVoidReason(trimToNull(reason));
        OtherIncomeEntry saved = entryRepository.save(entry);
        auditService.record("OTHER_INCOME", saved.getId(), "VOID", before, snapshot(saved), reason);
        return saved;
    }

    private OtherIncomeEntry revisePosted(
            OtherIncomeEntry entry,
            OtherIncomeRequest request,
            IncomeType type,
            Long tenantId,
            String shopId,
            Map<String, Object> before) {
        LocalDate newDate = request.getEntryDate() != null ? request.getEntryDate() : LocalDate.now();
        cashClosingGuard.assertOpen(entry.getEntryDate());
        cashClosingGuard.assertOpen(newDate);
        periodLockService.assertOpen(entry.getEntryDate());
        periodLockService.assertOpen(newDate);
        LedgerVoucher original = voucherRepository
                .findDetailedByIdAndTenantIdAndShopId(entry.getVoucherId(), tenantId, shopId)
                .orElseThrow(() -> new IllegalArgumentException("Posted voucher not found"));
        CashbookPostingSupport.assertNotReconciled(original);
        voucherRepository.save(CashbookPostingSupport.reverse(
                original,
                tenantId,
                shopId,
                CashbookPostingSupport.uniqueNumber("OI-REV-", entry.getId()),
                SOURCE_OTHER_INCOME_REVISE,
                entry.getId(),
                "Revise other income #" + entry.getId() + " (reverses " + original.getVoucherNumber() + ")"));
        applyRequest(entry, request, type);
        LedgerVoucher reposted = postVoucher(
                entry,
                tenantId,
                shopId,
                SOURCE_OTHER_INCOME_REPOST,
                CashbookPostingSupport.uniqueNumber("OI-", entry.getId()));
        entry.setVoucherId(reposted.getId());
        entry.setStatus("POSTED");
        OtherIncomeEntry saved = entryRepository.save(entry);
        auditService.record("OTHER_INCOME", saved.getId(), "EDIT", before, snapshot(saved), "Posted reverse and repost");
        return saved;
    }

    private LedgerVoucher postVoucher(
            OtherIncomeEntry entry, Long tenantId, String shopId, String sourceType, String voucherNumber) {
        chartOfAccountsService.seedDefaults();
        LedgerAccount incomeAccount = accountRepository
                .findByIdAndTenantIdAndShopId(entry.getLedgerAccountId(), tenantId, shopId)
                .orElseThrow(() -> new IllegalArgumentException("Income ledger account missing"));
        double amount = CashbookPostingSupport.round2(entry.getAmount().doubleValue());
        if (amount <= 0) {
            throw new IllegalArgumentException("Amount must be greater than zero");
        }

        String mode = normalize(entry.getPaymentMode());
        String debitCode = CashbookPaymentModes.incomeDebitAccount(mode, entry.getCashAccountCode());
        LedgerAccount debitAccount = requireAccount(tenantId, shopId, debitCode);
        String voucherType = CashbookPaymentModes.isReceivableIncome(mode) ? "JOURNAL" : "RECEIPT";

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
                : "Other income " + entry.getIncomeTypeCode()
                        + (blank(entry.getPayerName()) ? "" : " — " + entry.getPayerName());
        voucher.setNarration(narr);
        voucher.addLine(CashbookPostingSupport.line(debitAccount.getId(), amount, 0, mode + " " + debitCode, 1));
        voucher.addLine(CashbookPostingSupport.line(incomeAccount.getId(), 0, amount, entry.getIncomeTypeCode(), 2));
        voucher.setTotalDebit(amount);
        voucher.setTotalCredit(amount);
        if (!VoucherService.isBalanced(voucher.getTotalDebit(), voucher.getTotalCredit())) {
            throw new IllegalArgumentException("Other income voucher not balanced");
        }
        return voucherRepository.save(voucher);
    }

    private IncomeType validateAndResolveType(OtherIncomeRequest request, Long tenantId, String shopId) {
        if (request == null || blank(request.getIncomeTypeCode()) || request.getAmount() == null
                || blank(request.getPaymentMode())) {
            throw new IllegalArgumentException("incomeTypeCode, amount and paymentMode are required");
        }
        if (request.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("amount must be greater than zero");
        }
        String typeCode = request.getIncomeTypeCode().trim().toUpperCase(Locale.ROOT);
        if (SALES_TYPES.contains(typeCode)) {
            throw new IllegalArgumentException(
                    "Sales receipts belong on invoices / POS. Do not re-enter billed sales as other income.");
        }
        String mode = CashbookPaymentModes.normalize(request.getPaymentMode());
        if (!CashbookPaymentModes.INCOME.contains(mode)) {
            throw new IllegalArgumentException("Unsupported paymentMode: " + request.getPaymentMode());
        }
        if (CashbookPaymentModes.isCheque(mode) && blank(request.getChequeNo())) {
            throw new IllegalArgumentException("Cheque number is required for cheque receipts");
        }
        return incomeTypeRepository
                .findByTenantIdAndShopIdAndCode(tenantId, shopId, typeCode)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unknown income type: " + request.getIncomeTypeCode() + " — seed defaults first"));
    }

    private void applyRequest(OtherIncomeEntry entry, OtherIncomeRequest request, IncomeType type) {
        entry.setEntryDate(request.getEntryDate() != null ? request.getEntryDate() : LocalDate.now());
        entry.setIncomeTypeCode(type.getCode());
        entry.setLedgerAccountId(type.getLedgerAccountId());
        entry.setAmount(request.getAmount().setScale(2, RoundingMode.HALF_UP));
        entry.setPaymentMode(CashbookPaymentModes.normalize(request.getPaymentMode()));
        entry.setCashAccountCode(trimToNull(request.getCashAccountCode()));
        entry.setPayerName(trimToNull(request.getPayerName()));
        entry.setNarration(trimToNull(request.getNarration()));
        entry.setBranchId(TrialBalanceMath.normalize(request.getBranchId()));
        entry.setReferenceNo(trimToNull(request.getReferenceNo()));
        entry.setNotes(trimToNull(request.getNotes()));
        entry.setChequeNo(trimToNull(request.getChequeNo()));
        entry.setChequeDate(request.getChequeDate());
        entry.setAttachmentUri(trimToNull(request.getAttachmentUri()));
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

    static Map<String, Object> snapshot(OtherIncomeEntry entry) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", entry.getId());
        map.put("entryDate", entry.getEntryDate());
        map.put("incomeTypeCode", entry.getIncomeTypeCode());
        map.put("amount", entry.getAmount());
        map.put("paymentMode", entry.getPaymentMode());
        map.put("payerName", entry.getPayerName());
        map.put("narration", entry.getNarration());
        map.put("status", entry.getStatus());
        map.put("voucherId", entry.getVoucherId());
        map.put("referenceNo", entry.getReferenceNo());
        map.put("chequeNo", entry.getChequeNo());
        return map;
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
