package com.shopmanagement.ledgerservice.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shopmanagement.ledgerservice.dto.CashTransferRequest;
import com.shopmanagement.ledgerservice.model.CashTransfer;
import com.shopmanagement.ledgerservice.model.LedgerAccount;
import com.shopmanagement.ledgerservice.model.LedgerVoucher;
import com.shopmanagement.ledgerservice.model.LedgerVoucherLine;
import com.shopmanagement.ledgerservice.repository.CashTransferRepository;
import com.shopmanagement.ledgerservice.repository.LedgerAccountRepository;
import com.shopmanagement.ledgerservice.repository.LedgerVoucherRepository;

@Service
public class CashTransferService {

    public static final String SOURCE = "CASH_TRANSFER";
    public static final String SOURCE_VOID = "CASH_TRANSFER_VOID";

    private final CashTransferRepository transferRepository;
    private final LedgerAccountRepository accountRepository;
    private final LedgerVoucherRepository voucherRepository;
    private final ChartOfAccountsService chartOfAccountsService;
    private final PeriodLockService periodLockService;
    private final CashClosingGuard cashClosingGuard;
    private final CashbookAuditService auditService;

    public CashTransferService(
            CashTransferRepository transferRepository,
            LedgerAccountRepository accountRepository,
            LedgerVoucherRepository voucherRepository,
            ChartOfAccountsService chartOfAccountsService,
            PeriodLockService periodLockService,
            CashClosingGuard cashClosingGuard,
            CashbookAuditService auditService) {
        this.transferRepository = transferRepository;
        this.accountRepository = accountRepository;
        this.voucherRepository = voucherRepository;
        this.chartOfAccountsService = chartOfAccountsService;
        this.periodLockService = periodLockService;
        this.cashClosingGuard = cashClosingGuard;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<CashTransfer> list(LocalDate from, LocalDate to) {
        FinanceAccess.requireFinanceAccess();
        LocalDate fromDate = from != null ? from : LocalDate.now().withDayOfMonth(1);
        LocalDate toDate = to != null ? to : LocalDate.now();
        return transferRepository.findByTenantIdAndShopIdAndTransferDateBetweenOrderByTransferDateDescIdDesc(
                FinanceAccess.requireTenantId(), FinanceAccess.requireShopId(), fromDate, toDate);
    }

    @Transactional
    public CashTransfer create(CashTransferRequest request) {
        FinanceAccess.requireFinanceAccess();
        if (request == null || request.getAmount() == null || request.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Transfer amount must be greater than zero");
        }
        String from = normalize(request.getFromAccountCode());
        String to = normalize(request.getToAccountCode());
        if (from.isEmpty() || to.isEmpty() || from.equals(to)) {
            throw new IllegalArgumentException("Transfer accounts must be two different cash or bank accounts");
        }
        LocalDate date = request.getTransferDate() != null ? request.getTransferDate() : LocalDate.now();
        periodLockService.assertOpen(date);
        cashClosingGuard.assertOpen(date);
        chartOfAccountsService.seedDefaults();

        Long tenantId = FinanceAccess.requireTenantId();
        String shopId = FinanceAccess.requireShopId();
        LedgerAccount fromAccount = requireCashBankAccount(tenantId, shopId, from);
        LedgerAccount toAccount = requireCashBankAccount(tenantId, shopId, to);
        double amount = request.getAmount().setScale(2, RoundingMode.HALF_UP).doubleValue();

        CashTransfer transfer = new CashTransfer();
        transfer.setTenantId(tenantId);
        transfer.setShopId(shopId);
        transfer.setTransferDate(date);
        transfer.setFromAccountCode(from);
        transfer.setToAccountCode(to);
        transfer.setAmount(request.getAmount().setScale(2, RoundingMode.HALF_UP));
        transfer.setReferenceNo(trim(request.getReferenceNo()));
        transfer.setNarration(trim(request.getNarration()));
        transfer.setCreatedBy(FinanceAccess.currentUsername());
        transfer.setStatus("POSTED");
        transfer = transferRepository.save(transfer);

        LedgerVoucher voucher = new LedgerVoucher();
        voucher.setTenantId(tenantId);
        voucher.setShopId(shopId);
        voucher.setVoucherNumber("XFER-" + transfer.getId());
        voucher.setVoucherDate(date);
        voucher.setVoucherType("CONTRA");
        voucher.setStatus("POSTED");
        voucher.setPostedAt(LocalDateTime.now());
        voucher.setSourceType(SOURCE);
        voucher.setSourceId(transfer.getId());
        voucher.setNarration(transfer.getNarration() != null
                ? transfer.getNarration()
                : "Transfer " + from + " to " + to);
        voucher.addLine(line(toAccount.getId(), amount, 0, "Transfer in", 1));
        voucher.addLine(line(fromAccount.getId(), 0, amount, "Transfer out", 2));
        voucher.setTotalDebit(amount);
        voucher.setTotalCredit(amount);
        LedgerVoucher saved = voucherRepository.save(voucher);
        transfer.setVoucherId(saved.getId());
        transfer = transferRepository.save(transfer);
        auditService.record("CASH_TRANSFER", transfer.getId(), "CREATE", null, transfer, null);
        return transfer;
    }

    @Transactional(readOnly = true)
    public CashTransfer get(Long id) {
        FinanceAccess.requireFinanceAccess();
        return transferRepository
                .findByIdAndTenantIdAndShopId(id, FinanceAccess.requireTenantId(), FinanceAccess.requireShopId())
                .orElseThrow(() -> new IllegalArgumentException("Transfer not found: " + id));
    }

    @Transactional
    public CashTransfer voidTransfer(Long id, String reason) {
        FinanceAccess.requireFinanceAccess();
        CashTransfer transfer = get(id);
        if ("VOID".equalsIgnoreCase(transfer.getStatus())) {
            return transfer;
        }
        periodLockService.assertOpen(transfer.getTransferDate());
        cashClosingGuard.assertOpen(transfer.getTransferDate());
        Long tenantId = FinanceAccess.requireTenantId();
        String shopId = FinanceAccess.requireShopId();
        LedgerVoucher original = voucherRepository
                .findDetailedByIdAndTenantIdAndShopId(transfer.getVoucherId(), tenantId, shopId)
                .orElseThrow(() -> new IllegalArgumentException("Posted voucher not found for transfer"));
        CashbookPostingSupport.assertNotReconciled(original);
        Optional<LedgerVoucher> existingVoid = voucherRepository.findDetailedBySource(
                tenantId, shopId, SOURCE_VOID, transfer.getId());
        if (existingVoid.isEmpty()) {
            voucherRepository.save(CashbookPostingSupport.reverse(
                    original,
                    tenantId,
                    shopId,
                    CashbookPostingSupport.uniqueNumber("XFER-VOID-", transfer.getId()),
                    SOURCE_VOID,
                    transfer.getId(),
                    "Void transfer #" + transfer.getId() + " (reverses " + original.getVoucherNumber() + ")"));
        }
        transfer.setStatus("VOID");
        CashTransfer saved = transferRepository.save(transfer);
        auditService.record("CASH_TRANSFER", saved.getId(), "VOID", null, saved, reason);
        return saved;
    }

    private LedgerAccount requireCashBankAccount(Long tenantId, String shopId, String code) {
        LedgerAccount account = accountRepository
                .findByTenantIdAndShopIdAndCode(tenantId, shopId, code)
                .orElseThrow(() -> new IllegalArgumentException("Missing ledger account " + code));
        if (!"ASSET".equalsIgnoreCase(account.getAccountType())) {
            throw new IllegalArgumentException("Transfers are allowed only between cash and bank asset accounts");
        }
        String normalized = code.toUpperCase(Locale.ROOT);
        if (!"1000".equals(normalized) && !normalized.startsWith("101")) {
            throw new IllegalArgumentException("Transfers are allowed only between Cash (1000) and Bank accounts (101x)");
        }
        return account;
    }

    private static LedgerVoucherLine line(Long accountId, double debit, double credit, String narration, int lineNo) {
        LedgerVoucherLine line = new LedgerVoucherLine();
        line.setAccountId(accountId);
        line.setDebit(debit);
        line.setCredit(credit);
        line.setLineNarration(narration);
        line.setLineNo(lineNo);
        return line;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim();
    }

    private static String trim(String value) {
        if (value == null) {
            return null;
        }
        String t = value.trim();
        return t.isEmpty() ? null : t;
    }
}
