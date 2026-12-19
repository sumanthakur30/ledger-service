package com.shopmanagement.ledgerservice.service;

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

import com.shopmanagement.ledgerservice.config.ExpenseModuleProperties;
import com.shopmanagement.ledgerservice.dto.ExpenseEntryRequest;
import com.shopmanagement.ledgerservice.filter.RequestIdFilter;
import com.shopmanagement.ledgerservice.model.ExpenseCategory;
import com.shopmanagement.ledgerservice.model.ExpenseEntry;
import com.shopmanagement.ledgerservice.repository.ExpenseCategoryRepository;
import com.shopmanagement.ledgerservice.repository.ExpenseEntryRepository;
import com.shopmanagement.ledgerservice.repository.LedgerAccountRepository;
import com.shopmanagement.ledgerservice.repository.LedgerVoucherRepository;

class ExpenseEntryServiceGuardTest {

    private ExpenseEntryRepository entryRepository;
    private ExpenseCategoryRepository categoryRepository;
    private LedgerVoucherRepository voucherRepository;
    private PeriodLockService periodLockService;
    private CashClosingGuard cashClosingGuard;
    private ExpenseEntryService service;

    @BeforeEach
    void setUp() {
        entryRepository = mock(ExpenseEntryRepository.class);
        categoryRepository = mock(ExpenseCategoryRepository.class);
        voucherRepository = mock(LedgerVoucherRepository.class);
        periodLockService = mock(PeriodLockService.class);
        cashClosingGuard = mock(CashClosingGuard.class);
        CashbookAuditService auditService = mock(CashbookAuditService.class);
        ExpenseModuleProperties properties = new ExpenseModuleProperties();
        service = new ExpenseEntryService(
                entryRepository,
                categoryRepository,
                mock(LedgerAccountRepository.class),
                voucherRepository,
                mock(ChartOfAccountsService.class),
                periodLockService,
                properties,
                cashClosingGuard,
                auditService);
        threadLocal("currentTenantId").set(25L);
        threadLocal("currentShopId").set("ANA-01");
        threadLocal("currentRole").set("SHOP_OWNER");
        threadLocal("currentPermissions").set(List.of("MANAGE_FINANCE"));
        ExpenseCategory category = new ExpenseCategory();
        category.setId(3L);
        when(categoryRepository.findByIdAndTenantIdAndShopId(3L, 25L, "ANA-01")).thenReturn(Optional.of(category));
    }

    @AfterEach
    void tearDown() {
        threadLocal("currentTenantId").remove();
        threadLocal("currentShopId").remove();
        threadLocal("currentRole").remove();
        threadLocal("currentPermissions").remove();
    }

    @Test
    void rejectsNonPositiveAmount() {
        ExpenseEntryRequest request = baseRequest();
        request.setAmount(BigDecimal.ZERO);
        assertThrows(IllegalArgumentException.class, () -> service.create(request));
        verify(entryRepository, never()).save(any());
    }

    @Test
    void chequeWithoutNumberIsRejected() {
        ExpenseEntryRequest request = baseRequest();
        request.setPaymentMode("CHEQUE");
        assertThrows(IllegalArgumentException.class, () -> service.create(request));
    }

    @Test
    void voidedExpenseCannotBeEdited() {
        ExpenseEntry entry = new ExpenseEntry();
        entry.setId(4L);
        entry.setStatus("VOID");
        when(entryRepository.findByIdAndTenantIdAndShopId(4L, 25L, "ANA-01")).thenReturn(Optional.of(entry));
        assertThrows(IllegalArgumentException.class, () -> service.update(4L, baseRequest()));
    }

    @Test
    void otherShopCannotReadExpense() {
        when(entryRepository.findByIdAndTenantIdAndShopId(8L, 25L, "ANA-01")).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class, () -> service.get(8L));
    }

    private static ExpenseEntryRequest baseRequest() {
        ExpenseEntryRequest request = new ExpenseEntryRequest();
        request.setEntryDate(LocalDate.of(2026, 12, 19));
        request.setCategoryId(3L);
        request.setAmount(new BigDecimal("500.00"));
        request.setPaymentMode("CASH");
        return request;
    }

    @SuppressWarnings("unchecked")
    private <T> ThreadLocal<T> threadLocal(String fieldName) {
        return (ThreadLocal<T>) ReflectionTestUtils.getField(RequestIdFilter.class, fieldName);
    }
}
