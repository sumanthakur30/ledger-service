package com.shopmanagement.ledgerservice.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.shopmanagement.ledgerservice.dto.AccountBookResponse;
import com.shopmanagement.ledgerservice.dto.BooksReconcileResponse;
import com.shopmanagement.ledgerservice.dto.PartyReconcileResponse;
import com.shopmanagement.ledgerservice.dto.PartyReconcileResponse.ControlCompare;
import com.shopmanagement.ledgerservice.dto.TrialBalanceRow;
import com.shopmanagement.ledgerservice.filter.RequestIdFilter;

class BooksReconcileServiceTest {

    private PartySubLedgerService partySubLedgerService;
    private VoucherService voucherService;
    private AccountBookService accountBookService;
    private ChartOfAccountsService chartOfAccountsService;
    private BooksReconcileService service;

    @BeforeEach
    void setUp() {
        partySubLedgerService = mock(PartySubLedgerService.class);
        voucherService = mock(VoucherService.class);
        accountBookService = mock(AccountBookService.class);
        chartOfAccountsService = mock(ChartOfAccountsService.class);
        service = new BooksReconcileService(
                partySubLedgerService, voucherService, accountBookService, chartOfAccountsService);
        threadLocal("currentTenantId").set(1L);
        threadLocal("currentShopId").set("SHOP-1");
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
    void surfacesInventoryAndCashDifferencesWithoutPlugging() {
        LocalDate asOf = LocalDate.of(2026, 6, 30);
        when(partySubLedgerService.reconcile(asOf)).thenReturn(new PartyReconcileResponse(
                asOf,
                new ControlCompare("1100", "CUSTOMER", 200, 150, 50),
                new ControlCompare("2000", "SUPPLIER", 80, 80, 0)));
        when(voucherService.trialBalance(asOf)).thenReturn(List.of(
                row("1000", "ASSET", 1000, 0),
                row("1010", "ASSET", 5000, 0),
                row("1200", "ASSET", 12000, 0)));
        when(accountBookService.book(eq("1000"), eq(asOf), eq(asOf)))
                .thenReturn(book("1000", 1000));
        when(accountBookService.book(eq("1010"), eq(asOf), eq(asOf)))
                .thenReturn(book("1010", 5000));

        BooksReconcileResponse response = service.reconcile(asOf, 11500.0, 950.0, null);

        assertEquals(50.0, response.debtors().difference(), 0.001);
        assertTrue(response.inventory().externalProvided());
        assertEquals(500.0, response.inventory().difference(), 0.001);
        assertTrue(response.cash().externalProvided());
        assertEquals(50.0, response.cash().difference(), 0.001);
        assertFalse(response.bank().externalProvided());
        assertNull(response.bank().difference());
    }

    private static TrialBalanceRow row(String code, String type, double debit, double credit) {
        return new TrialBalanceRow(1L, code, code, type, debit, credit);
    }

    private static AccountBookResponse book(String code, double closing) {
        return new AccountBookResponse(
                code, code, 1L, LocalDate.of(2026, 6, 30), LocalDate.of(2026, 6, 30),
                closing, 0, 0, closing, List.of());
    }

    @SuppressWarnings("unchecked")
    private static <T> ThreadLocal<T> threadLocal(String field) {
        return (ThreadLocal<T>) ReflectionTestUtils.getField(RequestIdFilter.class, field);
    }
}
