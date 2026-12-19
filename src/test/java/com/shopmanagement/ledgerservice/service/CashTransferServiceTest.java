package com.shopmanagement.ledgerservice.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.shopmanagement.ledgerservice.dto.CashTransferRequest;
import com.shopmanagement.ledgerservice.filter.RequestIdFilter;
import com.shopmanagement.ledgerservice.model.CashTransfer;
import com.shopmanagement.ledgerservice.model.LedgerAccount;
import com.shopmanagement.ledgerservice.model.LedgerVoucher;
import com.shopmanagement.ledgerservice.repository.CashTransferRepository;
import com.shopmanagement.ledgerservice.repository.LedgerAccountRepository;
import com.shopmanagement.ledgerservice.repository.LedgerVoucherRepository;

class CashTransferServiceTest {

    private CashTransferRepository transferRepository;
    private LedgerAccountRepository accountRepository;
    private LedgerVoucherRepository voucherRepository;
    private ChartOfAccountsService chartOfAccountsService;
    private PeriodLockService periodLockService;
    private CashClosingGuard cashClosingGuard;
    private CashbookAuditService auditService;
    private CashTransferService service;

    @BeforeEach
    void setUp() {
        transferRepository = mock(CashTransferRepository.class);
        accountRepository = mock(LedgerAccountRepository.class);
        voucherRepository = mock(LedgerVoucherRepository.class);
        chartOfAccountsService = mock(ChartOfAccountsService.class);
        periodLockService = mock(PeriodLockService.class);
        cashClosingGuard = mock(CashClosingGuard.class);
        auditService = mock(CashbookAuditService.class);
        service = new CashTransferService(
                transferRepository,
                accountRepository,
                voucherRepository,
                chartOfAccountsService,
                periodLockService,
                cashClosingGuard,
                auditService);
        threadLocal("currentTenantId").set(25L);
        threadLocal("currentShopId").set("ANA-01");
        threadLocal("currentRole").set("SHOP_OWNER");
        threadLocal("currentPermissions").set(List.of("MANAGE_FINANCE"));
    }

    @AfterEach
    void tearDown() {
        threadLocal("currentTenantId").remove();
        threadLocal("currentShopId").remove();
        threadLocal("currentRole").remove();
        threadLocal("currentPermissions").remove();
    }

    @Test
    void cashToBankPostsContraAndDoesNotUseIncomeSource() {
        when(accountRepository.findByTenantIdAndShopIdAndCode(25L, "ANA-01", "1000"))
                .thenReturn(Optional.of(asset(1L, "1000")));
        when(accountRepository.findByTenantIdAndShopIdAndCode(25L, "ANA-01", "1010"))
                .thenReturn(Optional.of(asset(2L, "1010")));
        when(transferRepository.save(any(CashTransfer.class))).thenAnswer(inv -> {
            CashTransfer row = inv.getArgument(0);
            if (row.getId() == null) {
                row.setId(7L);
            }
            return row;
        });
        when(voucherRepository.save(any(LedgerVoucher.class))).thenAnswer(inv -> {
            LedgerVoucher voucher = inv.getArgument(0);
            voucher.setId(90L);
            return voucher;
        });

        CashTransferRequest request = new CashTransferRequest();
        request.setTransferDate(LocalDate.of(2026, 12, 19));
        request.setFromAccountCode("1000");
        request.setToAccountCode("1010");
        request.setAmount(new BigDecimal("5000.00"));

        CashTransfer saved = service.create(request);
        assertEquals("POSTED", saved.getStatus());
        assertEquals(90L, saved.getVoucherId());
        verify(voucherRepository).save(any(LedgerVoucher.class));
        verify(periodLockService).assertOpen(LocalDate.of(2026, 12, 19));
        verify(cashClosingGuard).assertOpen(LocalDate.of(2026, 12, 19));
    }

    @Test
    void sameAccountTransferIsRejected() {
        CashTransferRequest request = new CashTransferRequest();
        request.setFromAccountCode("1000");
        request.setToAccountCode("1000");
        request.setAmount(new BigDecimal("100"));
        assertThrows(IllegalArgumentException.class, () -> service.create(request));
        verify(voucherRepository, never()).save(any());
    }

    @Test
    void expenseAccountCannotBeATransferBook() {
        when(accountRepository.findByTenantIdAndShopIdAndCode(25L, "ANA-01", "1000"))
                .thenReturn(Optional.of(asset(1L, "1000")));
        LedgerAccount expense = new LedgerAccount();
        expense.setId(9L);
        expense.setCode("5600");
        expense.setAccountType("EXPENSE");
        when(accountRepository.findByTenantIdAndShopIdAndCode(25L, "ANA-01", "5600"))
                .thenReturn(Optional.of(expense));
        CashTransferRequest request = new CashTransferRequest();
        request.setFromAccountCode("1000");
        request.setToAccountCode("5600");
        request.setAmount(new BigDecimal("100"));
        assertThrows(IllegalArgumentException.class, () -> service.create(request));
    }

    private static LedgerAccount asset(Long id, String code) {
        LedgerAccount account = new LedgerAccount();
        account.setId(id);
        account.setCode(code);
        account.setAccountType("ASSET");
        return account;
    }

    @SuppressWarnings("unchecked")
    private <T> ThreadLocal<T> threadLocal(String fieldName) {
        return (ThreadLocal<T>) ReflectionTestUtils.getField(RequestIdFilter.class, fieldName);
    }
}
