package com.shopmanagement.ledgerservice.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shopmanagement.ledgerservice.dto.AccountBookResponse;
import com.shopmanagement.ledgerservice.dto.CashbookDashboardResponse;
import com.shopmanagement.ledgerservice.dto.CashbookDashboardResponse.DailyFlow;
import com.shopmanagement.ledgerservice.dto.CashbookDashboardResponse.NamedAmount;
import com.shopmanagement.ledgerservice.model.ExpenseCategory;
import com.shopmanagement.ledgerservice.model.ExpenseEntry;
import com.shopmanagement.ledgerservice.model.LedgerAccount;
import com.shopmanagement.ledgerservice.model.LedgerVoucher;
import com.shopmanagement.ledgerservice.model.LedgerVoucherLine;
import com.shopmanagement.ledgerservice.model.OtherIncomeEntry;
import com.shopmanagement.ledgerservice.repository.ExpenseCategoryRepository;
import com.shopmanagement.ledgerservice.repository.ExpenseEntryRepository;
import com.shopmanagement.ledgerservice.repository.LedgerAccountRepository;
import com.shopmanagement.ledgerservice.repository.LedgerVoucherRepository;
import com.shopmanagement.ledgerservice.repository.OtherIncomeEntryRepository;

/**
 * Cashbook KPIs from posted GL balances. Period income/expense come from income and
 * expense accounts so cash/bank transfers are not counted as trading movement.
 */
@Service
public class CashbookDashboardService {

    private final AccountBookService accountBookService;
    private final ChartOfAccountsService chartOfAccountsService;
    private final LedgerAccountRepository accountRepository;
    private final LedgerVoucherRepository voucherRepository;
    private final ExpenseEntryRepository expenseEntryRepository;
    private final OtherIncomeEntryRepository otherIncomeEntryRepository;
    private final ExpenseCategoryRepository categoryRepository;

    public CashbookDashboardService(
            AccountBookService accountBookService,
            ChartOfAccountsService chartOfAccountsService,
            LedgerAccountRepository accountRepository,
            LedgerVoucherRepository voucherRepository,
            ExpenseEntryRepository expenseEntryRepository,
            OtherIncomeEntryRepository otherIncomeEntryRepository,
            ExpenseCategoryRepository categoryRepository) {
        this.accountBookService = accountBookService;
        this.chartOfAccountsService = chartOfAccountsService;
        this.accountRepository = accountRepository;
        this.voucherRepository = voucherRepository;
        this.expenseEntryRepository = expenseEntryRepository;
        this.otherIncomeEntryRepository = otherIncomeEntryRepository;
        this.categoryRepository = categoryRepository;
    }

    @Transactional
    public CashbookDashboardResponse dashboard(LocalDate from, LocalDate to) {
        FinanceAccess.requireFinanceAccess();
        chartOfAccountsService.ensureSystemDefaults();
        Long tenantId = FinanceAccess.requireTenantId();
        String shopId = FinanceAccess.requireShopId();
        LocalDate fromDate = from != null ? from : LocalDate.now().withDayOfMonth(1);
        LocalDate toDate = to != null ? to : LocalDate.now();
        if (toDate.isBefore(fromDate)) {
            throw new IllegalArgumentException("to must be on or after from");
        }

        AccountBookResponse cash = accountBookService.book("1000", fromDate, toDate);
        AccountBookResponse bank = accountBookService.book("1010", fromDate, toDate);

        Map<Long, LedgerAccount> accounts = new HashMap<>();
        for (LedgerAccount account : accountRepository.findByTenantIdAndShopIdOrderByCodeAsc(tenantId, shopId)) {
            accounts.put(account.getId(), account);
        }

        List<LedgerVoucher> period = voucherRepository.search(tenantId, shopId, fromDate, toDate, "");
        double periodIncome = 0;
        double periodExpense = 0;
        Map<String, Double> dailyIncome = new LinkedHashMap<>();
        Map<String, Double> dailyExpense = new LinkedHashMap<>();
        for (LocalDate d = fromDate; !d.isAfter(toDate); d = d.plusDays(1)) {
            dailyIncome.put(d.toString(), 0.0);
            dailyExpense.put(d.toString(), 0.0);
        }
        for (LedgerVoucher voucher : period) {
            if (!"POSTED".equalsIgnoreCase(voucher.getStatus()) || voucher.getLines() == null) {
                continue;
            }
            if (CashTransferService.SOURCE.equalsIgnoreCase(voucher.getSourceType())) {
                continue;
            }
            String day = voucher.getVoucherDate() != null ? voucher.getVoucherDate().toString() : fromDate.toString();
            for (LedgerVoucherLine line : voucher.getLines()) {
                LedgerAccount account = accounts.get(line.getAccountId());
                if (account == null) {
                    continue;
                }
                String type = account.getAccountType() == null ? "" : account.getAccountType().toUpperCase(Locale.ROOT);
                double debit = CashbookPostingSupport.safe(line.getDebit());
                double credit = CashbookPostingSupport.safe(line.getCredit());
                if ("INCOME".equals(type)) {
                    double net = credit - debit;
                    periodIncome += net;
                    dailyIncome.put(day, dailyIncome.getOrDefault(day, 0.0) + net);
                } else if ("EXPENSE".equals(type)) {
                    double net = debit - credit;
                    periodExpense += net;
                    dailyExpense.put(day, dailyExpense.getOrDefault(day, 0.0) + net);
                }
            }
        }

        List<ExpenseEntry> expenses = expenseEntryRepository.search(tenantId, shopId, fromDate, toDate, "", null);
        List<OtherIncomeEntry> incomes = otherIncomeEntryRepository.search(tenantId, shopId, fromDate, toDate, "");
        Map<Long, String> categoryNames = new HashMap<>();
        for (ExpenseCategory category : categoryRepository.findByTenantIdAndShopIdOrderBySortOrderAscCodeAsc(tenantId, shopId)) {
            categoryNames.put(category.getId(), category.getName());
        }
        Map<String, Double> byCategory = new LinkedHashMap<>();
        Map<String, Double> byMode = new LinkedHashMap<>();
        long pending = 0;
        for (ExpenseEntry row : expenses) {
            String status = row.getStatus() == null ? "" : row.getStatus().toUpperCase(Locale.ROOT);
            if ("DRAFT".equals(status) || "PENDING_APPROVAL".equals(status) || "APPROVED".equals(status)) {
                pending++;
            }
            if (!"POSTED".equals(status)) {
                continue;
            }
            String name = categoryNames.getOrDefault(row.getCategoryId(), "Uncategorised");
            byCategory.put(name, byCategory.getOrDefault(name, 0.0) + nz(row.getAmount()) + nz(row.getTaxAmount()));
            String mode = row.getPaymentMode() == null ? "OTHER" : row.getPaymentMode();
            byMode.put(mode, byMode.getOrDefault(mode, 0.0) + nz(row.getAmount()));
        }
        for (OtherIncomeEntry row : incomes) {
            String status = row.getStatus() == null ? "" : row.getStatus().toUpperCase(Locale.ROOT);
            if ("DRAFT".equals(status) || "PENDING_APPROVAL".equals(status) || "APPROVED".equals(status)) {
                pending++;
            }
            if (!"POSTED".equals(status)) {
                continue;
            }
            String mode = row.getPaymentMode() == null ? "OTHER" : row.getPaymentMode();
            byMode.put(mode, byMode.getOrDefault(mode, 0.0) + nz(row.getAmount()));
        }

        List<NamedAmount> categories = namedSorted(byCategory);
        List<NamedAmount> modes = namedSorted(byMode);
        List<DailyFlow> trend = new ArrayList<>();
        for (String day : dailyIncome.keySet()) {
            trend.add(new DailyFlow(day, round2(dailyIncome.get(day)), round2(dailyExpense.getOrDefault(day, 0.0))));
        }

        double cashOpen = cash.openingBalance();
        double bankOpen = bank.openingBalance();
        double cashClose = cash.closingBalance();
        double bankClose = bank.closingBalance();
        double netCashFlow = round2((cashClose + bankClose) - (cashOpen + bankOpen));

        return new CashbookDashboardResponse(
                fromDate.toString(),
                toDate.toString(),
                round2(cashClose),
                round2(bankClose),
                round2(periodIncome),
                round2(periodExpense),
                netCashFlow,
                pending,
                round2(controlBalance(tenantId, shopId, accounts, "1100", toDate, true)),
                round2(controlBalance(tenantId, shopId, accounts, "2000", toDate, false)),
                categories,
                modes,
                trend);
    }

    private double controlBalance(
            Long tenantId,
            String shopId,
            Map<Long, LedgerAccount> accounts,
            String code,
            LocalDate asOf,
            boolean debitNature) {
        LedgerAccount account = null;
        for (LedgerAccount row : accounts.values()) {
            if (code.equals(row.getCode())) {
                account = row;
                break;
            }
        }
        if (account == null) {
            return 0;
        }
        List<LedgerVoucher> vouchers = voucherRepository.search(
                tenantId, shopId, LocalDate.of(2000, 1, 1), asOf, "");
        double net = 0;
        for (LedgerVoucher voucher : vouchers) {
            if (!"POSTED".equalsIgnoreCase(voucher.getStatus()) || voucher.getLines() == null) {
                continue;
            }
            for (LedgerVoucherLine line : voucher.getLines()) {
                if (account.getId().equals(line.getAccountId())) {
                    net += CashbookPostingSupport.safe(line.getDebit()) - CashbookPostingSupport.safe(line.getCredit());
                }
            }
        }
        return debitNature ? net : -net;
    }

    private static List<NamedAmount> namedSorted(Map<String, Double> source) {
        List<NamedAmount> rows = new ArrayList<>();
        source.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue(Comparator.reverseOrder()))
                .forEach(e -> rows.add(CashbookDashboardResponse.named(e.getKey(), round2(e.getValue()))));
        return rows;
    }

    private static double nz(java.math.BigDecimal value) {
        return value == null ? 0 : value.doubleValue();
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
