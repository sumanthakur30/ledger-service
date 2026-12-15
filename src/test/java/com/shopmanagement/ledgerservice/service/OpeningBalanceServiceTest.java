package com.shopmanagement.ledgerservice.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import com.shopmanagement.ledgerservice.dto.OpeningBalanceRequest;
import com.shopmanagement.ledgerservice.dto.OpeningBalanceRequest.OpeningBalanceLine;
import com.shopmanagement.ledgerservice.dto.OpeningBalanceResponse;
import com.shopmanagement.ledgerservice.filter.RequestIdFilter;
import com.shopmanagement.ledgerservice.model.LedgerAccount;
import com.shopmanagement.ledgerservice.model.LedgerVoucher;
import com.shopmanagement.ledgerservice.model.ShopFiscalYear;
import com.shopmanagement.ledgerservice.repository.LedgerAccountRepository;
import com.shopmanagement.ledgerservice.repository.LedgerVoucherRepository;
import com.shopmanagement.ledgerservice.repository.ShopFiscalYearRepository;

class OpeningBalanceServiceTest {

    private ShopFiscalYearRepository yearRepository;
    private LedgerVoucherRepository voucherRepository;
    private LedgerAccountRepository accountRepository;
    private ChartOfAccountsService chartOfAccountsService;
    private PeriodLockService periodLockService;
    private FiscalYearService fiscalYearService;
    private OpeningBalanceService service;

    @BeforeEach
    void setUp() {
        yearRepository = mock(ShopFiscalYearRepository.class);
        voucherRepository = mock(LedgerVoucherRepository.class);
        accountRepository = mock(LedgerAccountRepository.class);
        chartOfAccountsService = mock(ChartOfAccountsService.class);
        periodLockService = mock(PeriodLockService.class);
        fiscalYearService = mock(FiscalYearService.class);
        service = new OpeningBalanceService(
                yearRepository,
                voucherRepository,
                accountRepository,
                chartOfAccountsService,
                periodLockService,
                fiscalYearService);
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
    void postsBalancedOpeningAndSetsOpeningTransferred() {
        ShopFiscalYear year = openYear(10L);
        when(yearRepository.findByIdAndTenantIdAndShopId(10L, 1L, "SHOP-1"))
                .thenReturn(Optional.of(year));
        when(voucherRepository.findDetailedBySource(1L, "SHOP-1", "OPENING_BALANCE", 10L))
                .thenReturn(Optional.empty());
        when(fiscalYearService.nextVoucherNumber(eq("OPENING"), any())).thenReturn("2026-27/OB/0001");
        when(accountRepository.findByTenantIdAndShopIdAndCode(1L, "SHOP-1", "1000"))
                .thenReturn(Optional.of(account(1L, "1000", "ASSET")));
        when(accountRepository.findByTenantIdAndShopIdAndCode(1L, "SHOP-1", "3000"))
                .thenReturn(Optional.of(account(2L, "3000", "EQUITY")));
        when(voucherRepository.save(any())).thenAnswer(inv -> {
            LedgerVoucher v = inv.getArgument(0);
            v.setId(99L);
            return v;
        });
        when(yearRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        OpeningBalanceRequest request = new OpeningBalanceRequest();
        request.getLines().add(line("1000", "50000.00", null));
        request.getLines().add(line("3000", null, "50000.00"));

        OpeningBalanceResponse response = service.post(10L, request);

        assertFalse(response.alreadyPosted());
        assertTrue(response.openingTransferred());
        assertEquals(99L, response.openingVoucherId());
        assertEquals(0, new BigDecimal("50000.00").compareTo(response.totalDebit()));
        assertEquals(0, new BigDecimal("50000.00").compareTo(response.totalCredit()));
        assertTrue(Boolean.TRUE.equals(year.getOpeningTransferred()));
        assertEquals(99L, year.getOpeningVoucherId());
        assertEquals(0, new BigDecimal("50000.00").compareTo(year.getOpeningTotalDebit()));

        ArgumentCaptor<LedgerVoucher> captor = ArgumentCaptor.forClass(LedgerVoucher.class);
        verify(voucherRepository).save(captor.capture());
        assertEquals("OPENING", captor.getValue().getVoucherType());
        assertEquals("OPENING_BALANCE", captor.getValue().getSourceType());
        assertEquals(10L, captor.getValue().getSourceId());
        assertEquals("POSTED", captor.getValue().getStatus());
        verify(periodLockService).assertOpen(LocalDate.of(2026, 4, 1));
    }

    @Test
    void rejectsUnbalancedOpening() {
        ShopFiscalYear year = openYear(10L);
        when(yearRepository.findByIdAndTenantIdAndShopId(10L, 1L, "SHOP-1"))
                .thenReturn(Optional.of(year));
        when(voucherRepository.findDetailedBySource(1L, "SHOP-1", "OPENING_BALANCE", 10L))
                .thenReturn(Optional.empty());
        when(fiscalYearService.nextVoucherNumber(eq("OPENING"), any())).thenReturn("2026-27/OB/0001");
        when(accountRepository.findByTenantIdAndShopIdAndCode(1L, "SHOP-1", "1000"))
                .thenReturn(Optional.of(account(1L, "1000", "ASSET")));
        when(accountRepository.findByTenantIdAndShopIdAndCode(1L, "SHOP-1", "3000"))
                .thenReturn(Optional.of(account(2L, "3000", "EQUITY")));

        OpeningBalanceRequest request = new OpeningBalanceRequest();
        request.getLines().add(line("1000", "50000.00", null));
        request.getLines().add(line("3000", null, "40000.00"));

        assertThrows(IllegalArgumentException.class, () -> service.post(10L, request));
        verify(voucherRepository, never()).save(any());
    }

    @Test
    void idempotentReturnDoesNotRewritePostedOpening() {
        ShopFiscalYear year = openYear(10L);
        LedgerVoucher existing = new LedgerVoucher();
        existing.setId(77L);
        existing.setVoucherDate(LocalDate.of(2026, 4, 1));
        existing.setTotalDebit(100.0);
        existing.setTotalCredit(100.0);
        existing.setStatus("POSTED");

        when(yearRepository.findByIdAndTenantIdAndShopId(10L, 1L, "SHOP-1"))
                .thenReturn(Optional.of(year));
        when(voucherRepository.findDetailedBySource(1L, "SHOP-1", "OPENING_BALANCE", 10L))
                .thenReturn(Optional.of(existing));
        when(yearRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        OpeningBalanceRequest request = new OpeningBalanceRequest();
        request.getLines().add(line("1000", "1.00", null));
        request.getLines().add(line("3000", null, "1.00"));

        OpeningBalanceResponse response = service.post(10L, request);

        assertTrue(response.alreadyPosted());
        assertEquals(77L, response.openingVoucherId());
        assertTrue(Boolean.TRUE.equals(year.getOpeningTransferred()));
        verify(voucherRepository, never()).save(any());
    }

    private static ShopFiscalYear openYear(Long id) {
        ShopFiscalYear year = new ShopFiscalYear();
        year.setId(id);
        year.setTenantId(1L);
        year.setShopId("SHOP-1");
        year.setCode("2026-27");
        year.setName("FY 2026-27");
        year.setStartDate(LocalDate.of(2026, 4, 1));
        year.setEndDate(LocalDate.of(2027, 3, 31));
        year.setStatus("OPEN");
        year.setOpeningTransferred(Boolean.FALSE);
        return year;
    }

    private static OpeningBalanceLine line(String code, String debit, String credit) {
        OpeningBalanceLine line = new OpeningBalanceLine();
        line.setAccountCode(code);
        if (debit != null) {
            line.setDebit(new BigDecimal(debit));
        }
        if (credit != null) {
            line.setCredit(new BigDecimal(credit));
        }
        return line;
    }

    private static LedgerAccount account(Long id, String code, String type) {
        LedgerAccount a = new LedgerAccount();
        a.setId(id);
        a.setCode(code);
        a.setName(code);
        a.setAccountType(type);
        return a;
    }

    @SuppressWarnings("unchecked")
    private static <T> ThreadLocal<T> threadLocal(String field) {
        return (ThreadLocal<T>) ReflectionTestUtils.getField(RequestIdFilter.class, field);
    }
}
