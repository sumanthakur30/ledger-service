package com.shopmanagement.ledgerservice.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.shopmanagement.ledgerservice.dto.CollectionReceiptVoucherRequest;
import com.shopmanagement.ledgerservice.dto.GoodsReceiptVoucherRequest;
import com.shopmanagement.ledgerservice.dto.PosSaleVoucherRequest;
import com.shopmanagement.ledgerservice.dto.SalesInvoiceVoucherRequest;
import com.shopmanagement.ledgerservice.dto.SalesReturnVoucherRequest;
import com.shopmanagement.ledgerservice.dto.SupplierPaymentVoucherRequest;
import com.shopmanagement.ledgerservice.filter.RequestIdFilter;
import com.shopmanagement.ledgerservice.model.LedgerAccount;
import com.shopmanagement.ledgerservice.model.LedgerVoucher;
import com.shopmanagement.ledgerservice.model.LedgerVoucherLine;
import com.shopmanagement.ledgerservice.repository.LedgerAccountRepository;
import com.shopmanagement.ledgerservice.repository.LedgerVoucherRepository;

class PartyTagOnPostersTest {

    private LedgerVoucherRepository voucherRepository;
    private LedgerAccountRepository accountRepository;
    private PeriodLockService periodLockService;
    private ChartOfAccountsService chartOfAccountsService;

    @BeforeEach
    void setUp() {
        voucherRepository = mock(LedgerVoucherRepository.class);
        accountRepository = mock(LedgerAccountRepository.class);
        periodLockService = mock(PeriodLockService.class);
        chartOfAccountsService = mock(ChartOfAccountsService.class);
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
    void salesInvoiceTagsCustomerOnDebtorsLine() {
        SalesInvoiceVoucherService service = new SalesInvoiceVoucherService(
                voucherRepository, accountRepository, chartOfAccountsService, periodLockService);
        when(voucherRepository.findDetailedBySource(1L, "SHOP-1", "SALES_INVOICE", 10L))
                .thenReturn(Optional.empty());
        stubAccount("1100", 11L);
        stubAccount("4000", 40L);
        stubAccount("2110", 21L);
        stubAccount("2120", 22L);
        stubSave();

        SalesInvoiceVoucherRequest req = new SalesInvoiceVoucherRequest();
        req.setInvoiceId(10L);
        req.setInvoiceNumber("SI-10");
        req.setInvoiceDate(LocalDate.of(2026, 5, 1));
        req.setCustomerId(77L);
        req.setSubtotalAmount(100.0);
        req.setTaxAmount(18.0);
        req.setCgstAmount(9.0);
        req.setSgstAmount(9.0);
        req.setTotalAmount(118.0);

        LedgerVoucher saved = service.postFromSalesInvoice(req);
        LedgerVoucherLine ar = findPartyLine(saved);
        assertEquals(77L, ar.getPartyId());
        assertEquals(PartyLineSupport.CUSTOMER, ar.getPartyType());
        assertEquals(118.0, ar.getDebit(), 0.001);
    }

    @Test
    void posSaleTagsCustomerOnlyOnArPortion() {
        PosSaleVoucherService service = new PosSaleVoucherService(
                voucherRepository, accountRepository, chartOfAccountsService, periodLockService);
        when(voucherRepository.findDetailedBySource(1L, "SHOP-1", "POS_SALE", 3L))
                .thenReturn(Optional.empty());
        stubAccount("1000", 10L);
        stubAccount("1100", 11L);
        stubAccount("4000", 40L);
        stubSave();

        PosSaleVoucherRequest req = new PosSaleVoucherRequest();
        req.setOrderId(3L);
        req.setOrderNumber("POS-3");
        req.setOrderDate(LocalDate.of(2026, 5, 2));
        req.setCustomerId(55L);
        req.setTotalAmount(100.0);
        req.setTaxAmount(0.0);
        req.setPaidAmount(40.0);
        req.setPaymentMethod("CASH");
        req.setPaymentStatus("PARTIAL");

        LedgerVoucher saved = service.postFromPosSale(req);
        LedgerVoucherLine cash = saved.getLines().stream()
                .filter(l -> l.getAccountId().equals(10L)).findFirst().orElseThrow();
        assertNull(cash.getPartyId());
        LedgerVoucherLine ar = findPartyLine(saved);
        assertEquals(55L, ar.getPartyId());
        assertEquals(PartyLineSupport.CUSTOMER, ar.getPartyType());
        assertEquals(60.0, ar.getDebit(), 0.001);
    }

    @Test
    void collectionTagsCustomerOnArClear() {
        CollectionReceiptVoucherService service = new CollectionReceiptVoucherService(
                voucherRepository, accountRepository, chartOfAccountsService, periodLockService);
        when(voucherRepository.findDetailedBySource(1L, "SHOP-1", "COLLECTION", 12L))
                .thenReturn(Optional.empty());
        stubAccount("1000", 10L);
        stubAccount("1100", 11L);
        stubSave();

        CollectionReceiptVoucherRequest req = new CollectionReceiptVoucherRequest();
        req.setPaymentId(12L);
        req.setCustomerId(88L);
        req.setAmount(25.0);
        req.setPaymentMethod("CASH");
        req.setPaymentDate(LocalDate.of(2026, 5, 3));

        LedgerVoucher saved = service.postFromCollection(req);
        LedgerVoucherLine ar = findPartyLine(saved);
        assertEquals(88L, ar.getPartyId());
        assertEquals(25.0, ar.getCredit(), 0.001);
    }

    @Test
    void salesReturnTagsCustomerOnArReverse() {
        SalesReturnVoucherService service = new SalesReturnVoucherService(
                voucherRepository, accountRepository, chartOfAccountsService, periodLockService);
        when(voucherRepository.findDetailedBySource(1L, "SHOP-1", "SALES_RETURN", 4L))
                .thenReturn(Optional.empty());
        stubAccount("1100", 11L);
        stubAccount("4000", 40L);
        stubSave();

        SalesReturnVoucherRequest req = new SalesReturnVoucherRequest();
        req.setSalesReturnId(4L);
        req.setCustomerId(91L);
        req.setReturnDate(LocalDate.of(2026, 5, 4));
        req.setTotalAmount(50.0);
        req.setTaxAmount(0.0);

        LedgerVoucher saved = service.postFromSalesReturn(req);
        LedgerVoucherLine ar = findPartyLine(saved);
        assertEquals(91L, ar.getPartyId());
        assertEquals(50.0, ar.getCredit(), 0.001);
    }

    @Test
    void goodsReceiptTagsSupplierOnCreditors() {
        GoodsReceiptVoucherService service = new GoodsReceiptVoucherService(
                voucherRepository, accountRepository, chartOfAccountsService, periodLockService);
        when(voucherRepository.findDetailedBySource(1L, "SHOP-1", "GOODS_RECEIPT", 6L))
                .thenReturn(Optional.empty());
        stubAccount("1200", 12L);
        stubAccount("2000", 20L);
        stubSave();

        GoodsReceiptVoucherRequest req = new GoodsReceiptVoucherRequest();
        req.setGoodsReceiptId(6L);
        req.setSupplierId(15L);
        req.setReceiptDate(LocalDate.of(2026, 5, 5));
        req.setStockAmount(200.0);

        LedgerVoucher saved = service.postFromGoodsReceipt(req);
        LedgerVoucherLine ap = findPartyLine(saved);
        assertEquals(15L, ap.getPartyId());
        assertEquals(PartyLineSupport.SUPPLIER, ap.getPartyType());
        assertEquals(200.0, ap.getCredit(), 0.001);
    }

    @Test
    void supplierPaymentTagsSupplierOnApClear() {
        SupplierPaymentVoucherService service = new SupplierPaymentVoucherService(
                voucherRepository, accountRepository, chartOfAccountsService, periodLockService);
        when(voucherRepository.findDetailedBySource(1L, "SHOP-1", "SUPPLIER_PAYMENT", 8L))
                .thenReturn(Optional.empty());
        stubAccount("1000", 10L);
        stubAccount("2000", 20L);
        stubSave();

        SupplierPaymentVoucherRequest req = new SupplierPaymentVoucherRequest();
        req.setPaymentId(8L);
        req.setSupplierId(15L);
        req.setAmount(75.0);
        req.setPaymentMethod("CASH");
        req.setPaymentDate(LocalDate.of(2026, 5, 6));

        LedgerVoucher saved = service.postFromSupplierPayment(req);
        LedgerVoucherLine ap = findPartyLine(saved);
        assertEquals(15L, ap.getPartyId());
        assertEquals(75.0, ap.getDebit(), 0.001);
    }

    @Test
    void missingPartyIdLeavesLineUntagged() {
        GoodsReceiptVoucherService service = new GoodsReceiptVoucherService(
                voucherRepository, accountRepository, chartOfAccountsService, periodLockService);
        when(voucherRepository.findDetailedBySource(1L, "SHOP-1", "GOODS_RECEIPT", 99L))
                .thenReturn(Optional.empty());
        stubAccount("1200", 12L);
        stubAccount("2000", 20L);
        stubSave();

        GoodsReceiptVoucherRequest req = new GoodsReceiptVoucherRequest();
        req.setGoodsReceiptId(99L);
        req.setSupplierId(null);
        req.setReceiptDate(LocalDate.of(2026, 5, 7));
        req.setStockAmount(10.0);

        LedgerVoucher saved = service.postFromGoodsReceipt(req);
        LedgerVoucherLine ap = saved.getLines().stream()
                .filter(l -> l.getAccountId().equals(20L)).findFirst().orElseThrow();
        assertNull(ap.getPartyId());
        assertNull(ap.getPartyType());
    }

    private void stubAccount(String code, Long id) {
        when(accountRepository.findByTenantIdAndShopIdAndCode(1L, "SHOP-1", code))
                .thenReturn(Optional.of(account(id, code)));
    }

    private void stubSave() {
        when(voucherRepository.save(any(LedgerVoucher.class))).thenAnswer(inv -> {
            LedgerVoucher v = inv.getArgument(0);
            v.setId(100L);
            return v;
        });
        when(voucherRepository.findDetailedByIdAndTenantIdAndShopId(eq(100L), eq(1L), eq("SHOP-1")))
                .thenReturn(Optional.empty());
    }

    private static LedgerAccount account(Long id, String code) {
        LedgerAccount a = new LedgerAccount();
        a.setId(id);
        a.setCode(code);
        a.setName(code);
        a.setAccountType("ASSET");
        return a;
    }

    private static LedgerVoucherLine findPartyLine(LedgerVoucher voucher) {
        return voucher.getLines().stream()
                .filter(l -> l.getPartyId() != null)
                .findFirst()
                .orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private static <T> ThreadLocal<T> threadLocal(String field) {
        return (ThreadLocal<T>) ReflectionTestUtils.getField(RequestIdFilter.class, field);
    }
}
