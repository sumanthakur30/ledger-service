package com.shopmanagement.ledgerservice.service;

import java.time.LocalDate;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shopmanagement.ledgerservice.dto.AccountBookResponse;
import com.shopmanagement.ledgerservice.dto.BooksReconcileResponse;
import com.shopmanagement.ledgerservice.dto.BooksReconcileResponse.CashBankCompare;
import com.shopmanagement.ledgerservice.dto.BooksReconcileResponse.InventoryCompare;
import com.shopmanagement.ledgerservice.dto.PartyReconcileResponse;
import com.shopmanagement.ledgerservice.dto.TrialBalanceRow;

/**
 * Books reconcile hub: party AR/AP vs 1100/2000, inventory vs 1200 (optional external),
 * cash/bank book vs optional statement balances. Differences are always returned.
 */
@Service
public class BooksReconcileService {

    private static final String NOTE =
            "Differences are informational only — never auto-plugged. Post an adjustment "
                    + "voucher (or opening balance / party tags) when differences are material. "
                    + "Pass inventoryValuation / cashStatementBalance / bankStatementBalance "
                    + "when external stock or bank statement totals are known.";

    private final PartySubLedgerService partySubLedgerService;
    private final VoucherService voucherService;
    private final AccountBookService accountBookService;
    private final ChartOfAccountsService chartOfAccountsService;

    public BooksReconcileService(
            PartySubLedgerService partySubLedgerService,
            VoucherService voucherService,
            AccountBookService accountBookService,
            ChartOfAccountsService chartOfAccountsService) {
        this.partySubLedgerService = partySubLedgerService;
        this.voucherService = voucherService;
        this.accountBookService = accountBookService;
        this.chartOfAccountsService = chartOfAccountsService;
    }

    @Transactional
    public BooksReconcileResponse reconcile(
            LocalDate asOf,
            Double inventoryValuation,
            Double cashStatementBalance,
            Double bankStatementBalance) {
        LocalDate asOfDate = asOf != null ? asOf : LocalDate.now();
        chartOfAccountsService.seedDefaults();

        PartyReconcileResponse party = partySubLedgerService.reconcile(asOfDate);

        double glInventory = assetBalance(asOfDate, "1200");
        boolean invProvided = inventoryValuation != null;
        Double invDiff = invProvided
                ? CashFlowMath.round2(glInventory - inventoryValuation)
                : null;
        InventoryCompare inventory = new InventoryCompare(
                "1200",
                glInventory,
                inventoryValuation,
                invDiff,
                invProvided,
                invProvided
                        ? "difference = GL 1200 − external inventory valuation"
                        : "external inventory valuation not supplied — GL balance only");

        AccountBookResponse cashBook = accountBookService.book("1000", asOfDate, asOfDate);
        AccountBookResponse bankBook = accountBookService.book("1010", asOfDate, asOfDate);
        // Book closing as of date = opening before day + day's movement; use TB asset net for true as-of.
        double glCash = assetBalance(asOfDate, "1000");
        double glBank = assetBalance(asOfDate, "1010");

        CashBankCompare cash = cashCompare("1000", glCash, cashStatementBalance, cashBook);
        CashBankCompare bank = cashCompare("1010", glBank, bankStatementBalance, bankBook);

        return new BooksReconcileResponse(
                asOfDate,
                party.debtors(),
                party.creditors(),
                inventory,
                cash,
                bank,
                NOTE);
    }

    private static CashBankCompare cashCompare(
            String code, double glBalance, Double external, AccountBookResponse book) {
        boolean provided = external != null;
        Double diff = provided ? CashFlowMath.round2(glBalance - external) : null;
        String note;
        if (provided) {
            note = "difference = GL " + code + " − statement/external balance; "
                    + "cash-book closing on asOf day=" + book.closingBalance();
        } else {
            note = "external statement balance not supplied — GL book balance only "
                    + "(cash-book day closing=" + book.closingBalance() + ")";
        }
        return new CashBankCompare(code, glBalance, external, diff, provided, note);
    }

    private double assetBalance(LocalDate asOf, String code) {
        for (TrialBalanceRow row : voucherService.trialBalance(asOf)) {
            if (code.equals(row.code())) {
                return FinalAccountsService.signedNet(row);
            }
        }
        return 0;
    }
}
