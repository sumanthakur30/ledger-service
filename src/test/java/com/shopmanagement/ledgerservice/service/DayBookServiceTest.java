package com.shopmanagement.ledgerservice.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.shopmanagement.ledgerservice.dto.DayBookResponse;
import com.shopmanagement.ledgerservice.filter.RequestIdFilter;
import com.shopmanagement.ledgerservice.model.LedgerAccount;
import com.shopmanagement.ledgerservice.model.LedgerVoucher;
import com.shopmanagement.ledgerservice.model.LedgerVoucherLine;
import com.shopmanagement.ledgerservice.repository.LedgerAccountRepository;
import com.shopmanagement.ledgerservice.repository.LedgerVoucherRepository;

class DayBookServiceTest {

    private LedgerVoucherRepository voucherRepository;
    private LedgerAccountRepository accountRepository;
    private DayBookService service;

    @BeforeEach
    void setUp() {
        voucherRepository = mock(LedgerVoucherRepository.class);
        accountRepository = mock(LedgerAccountRepository.class);
        service = new DayBookService(voucherRepository, accountRepository);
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
    void listsPostedVouchersForDayAndSkipsDraft() {
        LedgerAccount cash = account(1L, "1000", "Cash");
        LedgerAccount capital = account(2L, "3000", "Capital");
        when(accountRepository.findByTenantIdAndShopIdOrderByCodeAsc(1L, "SHOP-1"))
                .thenReturn(List.of(cash, capital));

        LedgerVoucher posted = voucher(1L, "JV-1", "POSTED", 100, 100,
                line(1L, 100, 0), line(2L, 0, 100));
        LedgerVoucher draft = voucher(2L, "JV-2", "DRAFT", 50, 50,
                line(1L, 50, 0), line(2L, 0, 50));
        LocalDate day = LocalDate.of(2026, 6, 1);
        when(voucherRepository.search(eq(1L), eq("SHOP-1"), eq(day), eq(day), eq("")))
                .thenReturn(List.of(posted, draft));

        DayBookResponse response = service.dayBook(day);

        assertEquals(1, response.voucherCount());
        assertEquals(100.0, response.totalDebit(), 0.001);
        assertEquals(100.0, response.totalCredit(), 0.001);
        assertEquals("1000", response.vouchers().get(0).lines().get(0).accountCode());
    }

    private static LedgerVoucher voucher(
            Long id, String number, String status, double debit, double credit, LedgerVoucherLine... lines) {
        LedgerVoucher v = new LedgerVoucher();
        v.setId(id);
        v.setVoucherNumber(number);
        v.setVoucherType("JOURNAL");
        v.setStatus(status);
        v.setTotalDebit(debit);
        v.setTotalCredit(credit);
        for (LedgerVoucherLine line : lines) {
            v.addLine(line);
        }
        return v;
    }

    private static LedgerVoucherLine line(Long accountId, double debit, double credit) {
        LedgerVoucherLine line = new LedgerVoucherLine();
        line.setAccountId(accountId);
        line.setDebit(debit);
        line.setCredit(credit);
        return line;
    }

    private static LedgerAccount account(Long id, String code, String name) {
        LedgerAccount a = new LedgerAccount();
        a.setId(id);
        a.setCode(code);
        a.setName(name);
        a.setAccountType("ASSET");
        return a;
    }

    @SuppressWarnings("unchecked")
    private static <T> ThreadLocal<T> threadLocal(String field) {
        return (ThreadLocal<T>) ReflectionTestUtils.getField(RequestIdFilter.class, field);
    }
}
