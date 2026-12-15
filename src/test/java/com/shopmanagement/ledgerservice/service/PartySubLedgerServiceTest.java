package com.shopmanagement.ledgerservice.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

import com.shopmanagement.ledgerservice.dto.PartyOutstandingResponse;
import com.shopmanagement.ledgerservice.dto.PartyReconcileResponse;
import com.shopmanagement.ledgerservice.dto.PartyStatementResponse;
import com.shopmanagement.ledgerservice.filter.RequestIdFilter;
import com.shopmanagement.ledgerservice.model.LedgerAccount;
import com.shopmanagement.ledgerservice.model.LedgerVoucher;
import com.shopmanagement.ledgerservice.model.LedgerVoucherLine;
import com.shopmanagement.ledgerservice.repository.LedgerAccountRepository;
import com.shopmanagement.ledgerservice.repository.LedgerVoucherRepository;

class PartySubLedgerServiceTest {

    private LedgerVoucherRepository voucherRepository;
    private LedgerAccountRepository accountRepository;
    private PartySubLedgerService service;

    @BeforeEach
    void setUp() {
        voucherRepository = mock(LedgerVoucherRepository.class);
        accountRepository = mock(LedgerAccountRepository.class);
        service = new PartySubLedgerService(voucherRepository, accountRepository);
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
    void statementAndOutstandingFromTaggedLines() {
        LedgerVoucher invoice = voucher(
                1L, LocalDate.of(2026, 4, 1), "SI-1",
                partyLine(11L, 110L, PartyLineSupport.CUSTOMER, 200, 0));
        LedgerVoucher receipt = voucher(
                2L, LocalDate.of(2026, 4, 15), "RC-1",
                partyLine(11L, 110L, PartyLineSupport.CUSTOMER, 0, 50));
        when(voucherRepository.search(eq(1L), eq("SHOP-1"), any(), any(), eq("")))
                .thenReturn(List.of(invoice, receipt));

        PartyStatementResponse stmt = service.statement(
                "CUSTOMER", 110L, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 30));
        assertEquals(0.0, stmt.openingBalance(), 0.001);
        assertEquals(2, stmt.lines().size());
        assertEquals(150.0, stmt.closingBalance(), 0.001);

        PartyOutstandingResponse out = service.outstanding("CUSTOMER", 110L, LocalDate.of(2026, 4, 30));
        assertEquals(1, out.parties().size());
        assertEquals(150.0, out.totalOutstanding(), 0.001);
    }

    @Test
    void reconcileShowsGlVsPartyDifferenceForUntaggedControl() {
        LedgerAccount debtors = account(11L, "1100");
        LedgerAccount creditors = account(20L, "2000");
        when(accountRepository.findByTenantIdAndShopIdAndCode(1L, "SHOP-1", "1100"))
                .thenReturn(Optional.of(debtors));
        when(accountRepository.findByTenantIdAndShopIdAndCode(1L, "SHOP-1", "2000"))
                .thenReturn(Optional.of(creditors));

        // GL debtors 200, of which only 150 is party-tagged
        LedgerVoucherLine tagged = partyLine(11L, 5L, PartyLineSupport.CUSTOMER, 150, 0);
        LedgerVoucherLine untagged = new LedgerVoucherLine();
        untagged.setAccountId(11L);
        untagged.setDebit(50.0);
        untagged.setCredit(0.0);
        LedgerVoucher v = voucher(1L, LocalDate.of(2026, 5, 1), "MIX-1", tagged, untagged);

        when(voucherRepository.search(eq(1L), eq("SHOP-1"), any(), any(), eq("")))
                .thenReturn(List.of(v));

        PartyReconcileResponse recon = service.reconcile(LocalDate.of(2026, 5, 1));
        assertEquals(200.0, recon.debtors().glBalance(), 0.001);
        assertEquals(150.0, recon.debtors().partySum(), 0.001);
        assertEquals(50.0, recon.debtors().difference(), 0.001);
        assertEquals(0.0, recon.creditors().glBalance(), 0.001);
    }

    private static LedgerVoucher voucher(Long id, LocalDate date, String number, LedgerVoucherLine... lines) {
        LedgerVoucher v = new LedgerVoucher();
        v.setId(id);
        v.setVoucherDate(date);
        v.setVoucherNumber(number);
        v.setVoucherType("JOURNAL");
        v.setStatus("POSTED");
        v.setSourceType("TEST");
        v.setSourceId(id);
        for (LedgerVoucherLine line : lines) {
            v.addLine(line);
        }
        return v;
    }

    private static LedgerVoucherLine partyLine(
            Long accountId, Long partyId, String partyType, double debit, double credit) {
        LedgerVoucherLine line = new LedgerVoucherLine();
        line.setAccountId(accountId);
        line.setPartyId(partyId);
        line.setPartyType(partyType);
        line.setDebit(debit);
        line.setCredit(credit);
        line.setLineNarration("party");
        return line;
    }

    private static LedgerAccount account(Long id, String code) {
        LedgerAccount a = new LedgerAccount();
        a.setId(id);
        a.setCode(code);
        a.setName(code);
        a.setAccountType("ASSET");
        return a;
    }

    @SuppressWarnings("unchecked")
    private static <T> ThreadLocal<T> threadLocal(String field) {
        return (ThreadLocal<T>) ReflectionTestUtils.getField(RequestIdFilter.class, field);
    }
}
