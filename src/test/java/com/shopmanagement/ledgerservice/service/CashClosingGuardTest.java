package com.shopmanagement.ledgerservice.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.shopmanagement.ledgerservice.filter.RequestIdFilter;
import com.shopmanagement.ledgerservice.model.CashClosing;
import com.shopmanagement.ledgerservice.repository.CashClosingRepository;

class CashClosingGuardTest {

    private CashClosingRepository repository;
    private CashClosingGuard guard;

    @BeforeEach
    void setUp() {
        repository = mock(CashClosingRepository.class);
        guard = new CashClosingGuard(repository);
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
    void closedDayBlocksFurtherCashbookChanges() {
        CashClosing closed = new CashClosing();
        closed.setStatus("CLOSED");
        when(repository.findByTenantIdAndShopIdAndCloseDate(25L, "ANA-01", LocalDate.of(2026, 12, 19)))
                .thenReturn(Optional.of(closed));
        assertThrows(IllegalArgumentException.class, () -> guard.assertOpen(LocalDate.of(2026, 12, 19)));
    }

    @Test
    void reopenedDayAllowsChanges() {
        CashClosing reopened = new CashClosing();
        reopened.setStatus("REOPENED");
        when(repository.findByTenantIdAndShopIdAndCloseDate(25L, "ANA-01", LocalDate.of(2026, 12, 19)))
                .thenReturn(Optional.of(reopened));
        assertDoesNotThrow(() -> guard.assertOpen(LocalDate.of(2026, 12, 19)));
    }

    @SuppressWarnings("unchecked")
    private <T> ThreadLocal<T> threadLocal(String fieldName) {
        return (ThreadLocal<T>) ReflectionTestUtils.getField(RequestIdFilter.class, fieldName);
    }
}
