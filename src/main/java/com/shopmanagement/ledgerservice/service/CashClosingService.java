package com.shopmanagement.ledgerservice.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shopmanagement.ledgerservice.dto.AccountBookResponse;
import com.shopmanagement.ledgerservice.dto.CashClosingRequest;
import com.shopmanagement.ledgerservice.model.CashClosing;
import com.shopmanagement.ledgerservice.repository.CashClosingRepository;

@Service
public class CashClosingService {

    private final CashClosingRepository closingRepository;
    private final AccountBookService accountBookService;
    private final PeriodLockService periodLockService;
    private final CashbookAuditService auditService;
    private final ChartOfAccountsService chartOfAccountsService;

    public CashClosingService(
            CashClosingRepository closingRepository,
            AccountBookService accountBookService,
            PeriodLockService periodLockService,
            CashbookAuditService auditService,
            ChartOfAccountsService chartOfAccountsService) {
        this.closingRepository = closingRepository;
        this.accountBookService = accountBookService;
        this.periodLockService = periodLockService;
        this.auditService = auditService;
        this.chartOfAccountsService = chartOfAccountsService;
    }

    @Transactional
    public Map<String, Object> preview(LocalDate date) {
        FinanceAccess.requireFinanceAccess();
        chartOfAccountsService.ensureSystemDefaults();
        LocalDate closeDate = date != null ? date : LocalDate.now();
        AccountBookResponse book = accountBookService.book("1000", closeDate, closeDate);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("closeDate", closeDate.toString());
        body.put("openingCash", book.openingBalance());
        body.put("cashReceipts", book.periodDebit());
        body.put("cashPayments", book.periodCredit());
        body.put("expectedCash", book.closingBalance());
        closingRepository
                .findByTenantIdAndShopIdAndCloseDate(
                        FinanceAccess.requireTenantId(), FinanceAccess.requireShopId(), closeDate)
                .ifPresent(row -> body.put("closing", row));
        return body;
    }

    @Transactional(readOnly = true)
    public List<CashClosing> list(LocalDate from, LocalDate to) {
        FinanceAccess.requireFinanceAccess();
        LocalDate fromDate = from != null ? from : LocalDate.now().withDayOfMonth(1);
        LocalDate toDate = to != null ? to : LocalDate.now();
        return closingRepository.findByTenantIdAndShopIdAndCloseDateBetweenOrderByCloseDateDesc(
                FinanceAccess.requireTenantId(), FinanceAccess.requireShopId(), fromDate, toDate);
    }

    @Transactional
    public CashClosing close(CashClosingRequest request) {
        FinanceAccess.requireFinanceAccess();
        if (request == null || request.getCountedCash() == null) {
            throw new IllegalArgumentException("Counted cash is required");
        }
        LocalDate closeDate = request.getCloseDate() != null ? request.getCloseDate() : LocalDate.now();
        periodLockService.assertOpen(closeDate);
        Long tenantId = FinanceAccess.requireTenantId();
        String shopId = FinanceAccess.requireShopId();
        CashClosing existing = closingRepository.findByTenantIdAndShopIdAndCloseDate(tenantId, shopId, closeDate).orElse(null);
        if (existing != null && "CLOSED".equalsIgnoreCase(existing.getStatus())) {
            throw new IllegalArgumentException("Cash for " + closeDate + " is already closed");
        }
        AccountBookResponse book = accountBookService.book("1000", closeDate, closeDate);
        BigDecimal counted = request.getCountedCash().setScale(2, RoundingMode.HALF_UP);
        BigDecimal expected = BigDecimal.valueOf(book.closingBalance()).setScale(2, RoundingMode.HALF_UP);
        CashClosing row = existing != null ? existing : new CashClosing();
        row.setTenantId(tenantId);
        row.setShopId(shopId);
        row.setCloseDate(closeDate);
        row.setOpeningCash(scale(book.openingBalance()));
        row.setCashReceipts(scale(book.periodDebit()));
        row.setCashPayments(scale(book.periodCredit()));
        row.setExpectedCash(expected);
        row.setCountedCash(counted);
        row.setDifference(counted.subtract(expected));
        row.setRemarks(request.getRemarks());
        row.setStatus("CLOSED");
        row.setClosedBy(FinanceAccess.currentUsername());
        row.setClosedAt(LocalDateTime.now());
        row.setReopenedBy(null);
        row.setReopenedAt(null);
        row.setReopenReason(null);
        CashClosing saved = closingRepository.save(row);
        auditService.record("CASH_CLOSING", saved.getId(), "CLOSE", existing, saved, request.getRemarks());
        return saved;
    }

    @Transactional
    public CashClosing reopen(LocalDate date, String reason) {
        FinanceAccess.requireFinanceAccess();
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Reopen reason is required");
        }
        LocalDate closeDate = date != null ? date : LocalDate.now();
        CashClosing row = closingRepository
                .findByTenantIdAndShopIdAndCloseDate(
                        FinanceAccess.requireTenantId(), FinanceAccess.requireShopId(), closeDate)
                .orElseThrow(() -> new IllegalArgumentException("No cash closing for " + closeDate));
        if (!"CLOSED".equalsIgnoreCase(row.getStatus())) {
            return row;
        }
        row.setStatus("REOPENED");
        row.setReopenedBy(FinanceAccess.currentUsername());
        row.setReopenedAt(LocalDateTime.now());
        row.setReopenReason(reason.trim());
        CashClosing saved = closingRepository.save(row);
        auditService.record("CASH_CLOSING", saved.getId(), "REOPEN", null, saved, reason);
        return saved;
    }

    private static BigDecimal scale(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP);
    }
}
