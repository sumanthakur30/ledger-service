package com.shopmanagement.ledgerservice.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.shopmanagement.ledgerservice.dto.SalesReturnVoucherRequest;
import com.shopmanagement.ledgerservice.filter.RequestIdFilter;
import com.shopmanagement.ledgerservice.model.LedgerAccount;
import com.shopmanagement.ledgerservice.model.LedgerVoucher;
import com.shopmanagement.ledgerservice.model.LedgerVoucherLine;
import com.shopmanagement.ledgerservice.repository.LedgerAccountRepository;
import com.shopmanagement.ledgerservice.repository.LedgerVoucherRepository;

class SalesReturnVoucherServiceTest {

    private LedgerVoucherRepository voucherRepository;
    private LedgerAccountRepository accountRepository;
    private PeriodLockService periodLockService;
    private SalesReturnVoucherService service;

    @BeforeEach
    void setUp() {
        voucherRepository = mock(LedgerVoucherRepository.class);
        accountRepository = mock(LedgerAccountRepository.class);
        periodLockService = mock(PeriodLockService.class);
        service = new SalesReturnVoucherService(
                voucherRepository,
                accountRepository,
                mock(ChartOfAccountsService.class),
                periodLockService);
        threadLocal("currentTenantId").set(1L);
        threadLocal("currentShopId").set("SHOP-1");
        threadLocal("currentRole").set("SHOP_OWNER");
        threadLocal("currentPermissions").set(List.of("MANAGE_ORDERS"));
    }

    @AfterEach
    void tearDown() {
        threadLocal("currentTenantId").remove();
        threadLocal("currentShopId").remove();
        threadLocal("currentRole").remove();
        threadLocal("currentPermissions").remove();
    }

    @Test
    void secondCallIsIdempotent() {
        LedgerVoucher existing = new LedgerVoucher();
        existing.setId(55L);
        existing.setSourceType(SalesReturnVoucherService.SOURCE_SALES_RETURN);
        existing.setSourceId(4L);
        when(voucherRepository.findDetailedBySource(
                1L, "SHOP-1", SalesReturnVoucherService.SOURCE_SALES_RETURN, 4L))
                .thenReturn(Optional.of(existing));

        SalesReturnVoucherRequest request = baseRequest(4L);
        request.setCogsAmount(40.0);
        LedgerVoucher first = service.postFromSalesReturn(request);
        LedgerVoucher second = service.postFromSalesReturn(request);

        assertSame(existing, first);
        assertSame(existing, second);
        verify(voucherRepository, never()).save(any());
        verify(periodLockService, never()).assertOpen(any());
    }

    @Test
    void withoutCogsAmountPostsOnlyArSalesAndGst() {
        when(voucherRepository.findDetailedBySource(
                eq(1L), eq("SHOP-1"), eq(SalesReturnVoucherService.SOURCE_SALES_RETURN), eq(8L)))
                .thenReturn(Optional.empty());
        stubAccounts("1100", "4000", "2110", "2120");
        stubSave(99L);

        SalesReturnVoucherRequest request = baseRequest(8L);
        request.setCogsAmount(null);

        LedgerVoucher saved = service.postFromSalesReturn(request);

        assertEquals(99L, saved.getId());
        assertEquals(SalesReturnVoucherService.SOURCE_SALES_RETURN, saved.getSourceType());
        assertEquals(8L, saved.getSourceId());
        assertEquals("CREDIT_NOTE", saved.getVoucherType());
        assertEquals(118.0, saved.getTotalDebit(), 0.001);
        assertEquals(118.0, saved.getTotalCredit(), 0.001);
        assertEquals(4, saved.getLines().size());
        assertEquals(40L, saved.getLines().get(0).getAccountId());
        assertEquals(100.0, saved.getLines().get(0).getDebit(), 0.001);
        assertEquals(21L, saved.getLines().get(1).getAccountId());
        assertEquals(9.0, saved.getLines().get(1).getDebit(), 0.001);
        assertEquals(22L, saved.getLines().get(2).getAccountId());
        assertEquals(9.0, saved.getLines().get(2).getDebit(), 0.001);
        assertEquals(11L, saved.getLines().get(3).getAccountId());
        assertEquals(118.0, saved.getLines().get(3).getCredit(), 0.001);
        assertFalse(hasAccount(saved, 12L));
        assertFalse(hasAccount(saved, 53L));
        verify(periodLockService).assertOpen(LocalDate.of(2026, 8, 16));
        verify(accountRepository, never()).findByTenantIdAndShopIdAndCode(1L, "SHOP-1", "1200");
        verify(accountRepository, never()).findByTenantIdAndShopIdAndCode(1L, "SHOP-1", "5300");
    }

    @Test
    void withCogsAmountReversesStockAndCogs() {
        when(voucherRepository.findDetailedBySource(
                eq(1L), eq("SHOP-1"), eq(SalesReturnVoucherService.SOURCE_SALES_RETURN), eq(9L)))
                .thenReturn(Optional.empty());
        stubAccounts("1100", "4000", "2110", "2120", "1200", "5300");
        stubSave(88L);

        SalesReturnVoucherRequest request = baseRequest(9L);
        request.setCogsAmount(42.5);

        LedgerVoucher saved = service.postFromSalesReturn(request);

        assertEquals(88L, saved.getId());
        assertEquals(160.5, saved.getTotalDebit(), 0.001);
        assertEquals(160.5, saved.getTotalCredit(), 0.001);
        assertEquals(6, saved.getLines().size());

        LedgerVoucherLine stock = saved.getLines().get(4);
        assertEquals(12L, stock.getAccountId());
        assertEquals(42.5, stock.getDebit(), 0.001);
        assertEquals(0.0, stock.getCredit(), 0.001);
        assertTrue(stock.getLineNarration().startsWith("Stock restore"));

        LedgerVoucherLine cogs = saved.getLines().get(5);
        assertEquals(53L, cogs.getAccountId());
        assertEquals(0.0, cogs.getDebit(), 0.001);
        assertEquals(42.5, cogs.getCredit(), 0.001);
        assertTrue(cogs.getLineNarration().startsWith("COGS reverse"));

        verify(periodLockService).assertOpen(LocalDate.of(2026, 8, 16));
    }

    @Test
    void zeroCogsAmountOmitsStockAndCogsLines() {
        when(voucherRepository.findDetailedBySource(
                eq(1L), eq("SHOP-1"), eq(SalesReturnVoucherService.SOURCE_SALES_RETURN), eq(2L)))
                .thenReturn(Optional.empty());
        stubAccounts("1100", "4000", "2130");
        stubSave(77L);

        SalesReturnVoucherRequest request = baseRequest(2L);
        request.setTaxAmount(18.0);
        request.setCgstAmount(0.0);
        request.setSgstAmount(0.0);
        request.setIgstAmount(18.0);
        request.setCogsAmount(0.0);

        LedgerVoucher saved = service.postFromSalesReturn(request);

        assertEquals(118.0, saved.getTotalDebit(), 0.001);
        assertEquals(3, saved.getLines().size());
        assertFalse(hasAccount(saved, 12L));
        assertFalse(hasAccount(saved, 53L));
    }

    private void stubAccounts(String... codes) {
        for (String code : codes) {
            long id = switch (code) {
                case "1100" -> 11L;
                case "1200" -> 12L;
                case "4000" -> 40L;
                case "2110" -> 21L;
                case "2120" -> 22L;
                case "2130" -> 23L;
                case "5300" -> 53L;
                default -> Long.parseLong(code);
            };
            when(accountRepository.findByTenantIdAndShopIdAndCode(1L, "SHOP-1", code))
                    .thenReturn(Optional.of(account(id, code)));
        }
    }

    private void stubSave(long id) {
        when(voucherRepository.save(any(LedgerVoucher.class))).thenAnswer(inv -> {
            LedgerVoucher v = inv.getArgument(0);
            v.setId(id);
            return v;
        });
        when(voucherRepository.findDetailedByIdAndTenantIdAndShopId(id, 1L, "SHOP-1"))
                .thenReturn(Optional.empty());
    }

    private static SalesReturnVoucherRequest baseRequest(Long id) {
        SalesReturnVoucherRequest request = new SalesReturnVoucherRequest();
        request.setSalesReturnId(id);
        request.setReturnNumber("SR-" + id);
        request.setCreditNoteNumber("CN-" + id);
        request.setReturnDate(LocalDate.of(2026, 8, 16));
        request.setTotalAmount(118.0);
        request.setTaxAmount(18.0);
        request.setCgstAmount(9.0);
        request.setSgstAmount(9.0);
        request.setIgstAmount(0.0);
        request.setBranchId(7L);
        return request;
    }

    private static boolean hasAccount(LedgerVoucher voucher, Long accountId) {
        return voucher.getLines().stream().anyMatch(line -> accountId.equals(line.getAccountId()));
    }

    private static LedgerAccount account(Long id, String code) {
        LedgerAccount account = new LedgerAccount();
        account.setId(id);
        account.setCode(code);
        return account;
    }

    @SuppressWarnings("unchecked")
    private <T> ThreadLocal<T> threadLocal(String fieldName) {
        return (ThreadLocal<T>) ReflectionTestUtils.getField(RequestIdFilter.class, fieldName);
    }
}
