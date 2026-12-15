package com.shopmanagement.ledgerservice.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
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

import com.shopmanagement.ledgerservice.dto.ApItcVoucherRequest;
import com.shopmanagement.ledgerservice.dto.CollectionReceiptVoucherRequest;
import com.shopmanagement.ledgerservice.dto.CreditInterestVoucherRequest;
import com.shopmanagement.ledgerservice.dto.GoodsReceiptVoucherRequest;
import com.shopmanagement.ledgerservice.dto.LabCcSettlementVoucherRequest;
import com.shopmanagement.ledgerservice.dto.PurchaseDebitNoteVoucherRequest;
import com.shopmanagement.ledgerservice.dto.SalesReturnVoucherRequest;
import com.shopmanagement.ledgerservice.dto.SupplierPaymentVoucherRequest;
import com.shopmanagement.ledgerservice.filter.RequestIdFilter;
import com.shopmanagement.ledgerservice.model.LedgerAccount;
import com.shopmanagement.ledgerservice.repository.LedgerAccountRepository;
import com.shopmanagement.ledgerservice.repository.LedgerVoucherRepository;

/**
 * P0 safety: posters that previously bypassed period lock must call {@code assertOpen}
 * and must not save when the period is locked.
 */
class PeriodLockOnAutoPostersTest {

    private static final LocalDate LOCKED_DATE = LocalDate.of(2024, 3, 15);
    private static final String LOCK_MSG = "Accounting period locked through 2024-03-31 — cannot post voucher dated 2024-03-15";

    private LedgerVoucherRepository voucherRepository;
    private LedgerAccountRepository accountRepository;
    private ChartOfAccountsService chartOfAccountsService;
    private PeriodLockService periodLockService;

    @BeforeEach
    void setUp() {
        voucherRepository = mock(LedgerVoucherRepository.class);
        accountRepository = mock(LedgerAccountRepository.class);
        chartOfAccountsService = mock(ChartOfAccountsService.class);
        periodLockService = mock(PeriodLockService.class);
        when(voucherRepository.findDetailedBySource(eq(1L), eq("SHOP-1"), any(), any()))
                .thenReturn(Optional.empty());
        doThrow(new IllegalArgumentException(LOCK_MSG)).when(periodLockService).assertOpen(LOCKED_DATE);

        threadLocal("currentTenantId").set(1L);
        threadLocal("currentShopId").set("SHOP-1");
        threadLocal("currentRole").set("SHOP_OWNER");
        threadLocal("currentPermissions").set(List.of("MANAGE_ORDERS", "MANAGE_STOCKS", "PROCUREMENT_FINANCE"));
    }

    @AfterEach
    void tearDown() {
        threadLocal("currentTenantId").remove();
        threadLocal("currentShopId").remove();
        threadLocal("currentRole").remove();
        threadLocal("currentPermissions").remove();
    }

    @Test
    void goodsReceiptRespectsPeriodLock() {
        GoodsReceiptVoucherService service = new GoodsReceiptVoucherService(
                voucherRepository, accountRepository, chartOfAccountsService, periodLockService);
        GoodsReceiptVoucherRequest request = new GoodsReceiptVoucherRequest();
        request.setGoodsReceiptId(1L);
        request.setStockAmount(100.0);
        request.setReceiptDate(LOCKED_DATE);

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class, () -> service.postFromGoodsReceipt(request));
        assertTrue(ex.getMessage().contains("Accounting period locked"));
        verify(periodLockService).assertOpen(LOCKED_DATE);
        verify(voucherRepository, never()).save(any());
    }

    @Test
    void apItcRespectsPeriodLock() {
        ApItcVoucherService service = new ApItcVoucherService(
                voucherRepository, accountRepository, chartOfAccountsService, periodLockService);
        ApItcVoucherRequest request = new ApItcVoucherRequest();
        request.setApInvoiceId(2L);
        request.setTaxAmount(18.0);
        request.setCgstAmount(9.0);
        request.setSgstAmount(9.0);
        request.setInvoiceDate(LOCKED_DATE);

        assertThrows(IllegalArgumentException.class, () -> service.postFromApInvoice(request));
        verify(periodLockService).assertOpen(LOCKED_DATE);
        verify(voucherRepository, never()).save(any());
    }

    @Test
    void purchaseDebitNoteRespectsPeriodLock() {
        PurchaseDebitNoteVoucherService service = new PurchaseDebitNoteVoucherService(
                voucherRepository, accountRepository, chartOfAccountsService, periodLockService);
        PurchaseDebitNoteVoucherRequest request = new PurchaseDebitNoteVoucherRequest();
        request.setPurchaseReturnId(3L);
        request.setStockAmount(50.0);
        request.setTaxAmount(9.0);
        request.setCgstAmount(4.5);
        request.setSgstAmount(4.5);
        request.setReturnDate(LOCKED_DATE);

        assertThrows(IllegalArgumentException.class, () -> service.postFromPurchaseReturn(request));
        verify(periodLockService).assertOpen(LOCKED_DATE);
        verify(voucherRepository, never()).save(any());
    }

    @Test
    void supplierPaymentRespectsPeriodLock() {
        SupplierPaymentVoucherService service = new SupplierPaymentVoucherService(
                voucherRepository, accountRepository, chartOfAccountsService, periodLockService);
        SupplierPaymentVoucherRequest request = new SupplierPaymentVoucherRequest();
        request.setPaymentId(4L);
        request.setAmount(25.0);
        request.setPaymentMethod("CASH");
        request.setPaymentDate(LOCKED_DATE);

        assertThrows(IllegalArgumentException.class, () -> service.postFromSupplierPayment(request));
        verify(periodLockService).assertOpen(LOCKED_DATE);
        verify(voucherRepository, never()).save(any());
    }

    @Test
    void salesReturnRespectsPeriodLock() {
        SalesReturnVoucherService service = new SalesReturnVoucherService(
                voucherRepository, accountRepository, chartOfAccountsService, periodLockService);
        SalesReturnVoucherRequest request = new SalesReturnVoucherRequest();
        request.setSalesReturnId(5L);
        request.setTotalAmount(110.0);
        request.setReturnDate(LOCKED_DATE);

        assertThrows(IllegalArgumentException.class, () -> service.postFromSalesReturn(request));
        verify(periodLockService).assertOpen(LOCKED_DATE);
        verify(voucherRepository, never()).save(any());
    }

    @Test
    void collectionRespectsPeriodLock() {
        CollectionReceiptVoucherService service = new CollectionReceiptVoucherService(
                voucherRepository, accountRepository, chartOfAccountsService, periodLockService);
        CollectionReceiptVoucherRequest request = new CollectionReceiptVoucherRequest();
        request.setPaymentId(6L);
        request.setAmount(40.0);
        request.setPaymentMethod("CASH");
        request.setPaymentDate(LOCKED_DATE);

        assertThrows(IllegalArgumentException.class, () -> service.postFromCollection(request));
        verify(periodLockService).assertOpen(LOCKED_DATE);
        verify(voucherRepository, never()).save(any());
    }

    @Test
    void posCollectionRespectsPeriodLock() {
        CollectionReceiptVoucherService service = new CollectionReceiptVoucherService(
                voucherRepository, accountRepository, chartOfAccountsService, periodLockService);
        CollectionReceiptVoucherRequest request = new CollectionReceiptVoucherRequest();
        request.setPaymentId(7L);
        request.setAmount(15.0);
        request.setPaymentMethod("UPI");
        request.setPaymentDate(LOCKED_DATE);

        assertThrows(IllegalArgumentException.class, () -> service.postFromPosCollection(request));
        verify(periodLockService).assertOpen(LOCKED_DATE);
        verify(voucherRepository, never()).save(any());
    }

    @Test
    void creditInterestRespectsPeriodLock() {
        CreditInterestVoucherService service = new CreditInterestVoucherService(
                voucherRepository, accountRepository, chartOfAccountsService, periodLockService);
        CreditInterestVoucherRequest request = new CreditInterestVoucherRequest();
        request.setPostingId(8L);
        request.setAmount(5.0);
        request.setAsOfDate(LOCKED_DATE);

        assertThrows(IllegalArgumentException.class, () -> service.postFromCreditInterest(request));
        verify(periodLockService).assertOpen(LOCKED_DATE);
        verify(voucherRepository, never()).save(any());
    }

    @Test
    void labCcSettlementRespectsPeriodLock() {
        LabCcSettlementVoucherService service = new LabCcSettlementVoucherService(
                voucherRepository, accountRepository, chartOfAccountsService, periodLockService);
        LabCcSettlementVoucherRequest request = new LabCcSettlementVoucherRequest();
        request.setSettlementRunId(9L);
        request.setGrossAmount(100.0);
        request.setNetAmount(90.0);
        request.setTdsAmount(10.0);
        request.setVoucherDate(LOCKED_DATE);

        assertThrows(IllegalArgumentException.class, () -> service.postFromLabCcSettlement(request));
        verify(periodLockService).assertOpen(LOCKED_DATE);
        verify(voucherRepository, never()).save(any());
    }

    @Test
    void goodsReceiptCallsAssertOpenOnOpenPeriodBeforeSave() {
        PeriodLockService openLock = mock(PeriodLockService.class);
        GoodsReceiptVoucherService service = new GoodsReceiptVoucherService(
                voucherRepository, accountRepository, chartOfAccountsService, openLock);
        when(accountRepository.findByTenantIdAndShopIdAndCode(1L, "SHOP-1", "1200"))
                .thenReturn(Optional.of(account(12L, "1200")));
        when(accountRepository.findByTenantIdAndShopIdAndCode(1L, "SHOP-1", "2000"))
                .thenReturn(Optional.of(account(20L, "2000")));
        when(voucherRepository.save(any())).thenAnswer(inv -> {
            com.shopmanagement.ledgerservice.model.LedgerVoucher v = inv.getArgument(0);
            v.setId(99L);
            return v;
        });
        when(voucherRepository.findDetailedByIdAndTenantIdAndShopId(99L, 1L, "SHOP-1"))
                .thenReturn(Optional.empty());

        LocalDate openDate = LocalDate.of(2024, 5, 1);
        GoodsReceiptVoucherRequest request = new GoodsReceiptVoucherRequest();
        request.setGoodsReceiptId(10L);
        request.setStockAmount(80.0);
        request.setReceiptDate(openDate);

        service.postFromGoodsReceipt(request);

        verify(openLock).assertOpen(openDate);
        verify(voucherRepository).save(any());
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
