package com.shopmanagement.ledgerservice.service;

import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shopmanagement.ledgerservice.dto.AccountBookResponse;
import com.shopmanagement.ledgerservice.dto.CashFlowResponse;
import com.shopmanagement.ledgerservice.dto.CashFlowResponse.CashFlowLine;
import com.shopmanagement.ledgerservice.dto.CashFlowResponse.CashFlowSection;
import com.shopmanagement.ledgerservice.dto.ProfitAndLossResponse;
import com.shopmanagement.ledgerservice.dto.TrialBalanceRow;

/**
 * Indirect-style cash flow + actual cash/bank movement. Unexplained gaps are reported.
 */
@Service
public class CashFlowService {

    private static final String NOTE =
            "Cash flow bridges accrual net profit to cash/bank movement via Δ Debtors (1100), "
                    + "Δ Creditors (2000), and Δ Inventory (1200). unexplainedDifference = "
                    + "netCashMovement − impliedOperatingCash — never auto-plugged; post journals to clear gaps.";

    private final FinalAccountsService finalAccountsService;
    private final VoucherService voucherService;
    private final AccountBookService accountBookService;
    private final ChartOfAccountsService chartOfAccountsService;

    public CashFlowService(
            FinalAccountsService finalAccountsService,
            VoucherService voucherService,
            AccountBookService accountBookService,
            ChartOfAccountsService chartOfAccountsService) {
        this.finalAccountsService = finalAccountsService;
        this.voucherService = voucherService;
        this.accountBookService = accountBookService;
        this.chartOfAccountsService = chartOfAccountsService;
    }

    @Transactional
    public CashFlowResponse cashFlow(LocalDate from, LocalDate to) {
        LocalDate fromDate = from != null ? from : LocalDate.now().withDayOfMonth(1);
        LocalDate toDate = to != null ? to : LocalDate.now();
        if (fromDate.isAfter(toDate)) {
            throw new IllegalArgumentException("from must be on or before to");
        }

        chartOfAccountsService.seedDefaults();
        ProfitAndLossResponse pnl = finalAccountsService.profitAndLoss(fromDate, toDate);

        LocalDate dayBefore = fromDate.minusDays(1);
        List<TrialBalanceRow> openTb = voucherService.trialBalance(dayBefore);
        List<TrialBalanceRow> closeTb = voucherService.trialBalance(toDate);

        double openAr = assetNet(openTb, "1100");
        double closeAr = assetNet(closeTb, "1100");
        double changeAr = CashFlowMath.round2(closeAr - openAr);

        double openAp = liabilityNet(openTb, "2000");
        double closeAp = liabilityNet(closeTb, "2000");
        double changeAp = CashFlowMath.round2(closeAp - openAp);

        double openInv = assetNet(openTb, "1200");
        double closeInv = assetNet(closeTb, "1200");
        double changeInv = CashFlowMath.round2(closeInv - openInv);

        double implied = CashFlowMath.impliedOperatingCash(
                pnl.netProfit(), changeAr, changeAp, changeInv);

        AccountBookResponse cash = accountBookService.book("1000", fromDate, toDate);
        AccountBookResponse bank = accountBookService.book("1010", fromDate, toDate);
        double cashIn = CashFlowMath.round2(cash.periodDebit() + bank.periodDebit());
        double cashOut = CashFlowMath.round2(cash.periodCredit() + bank.periodCredit());
        double netCash = CashFlowMath.round2(cashIn - cashOut);
        double opening = CashFlowMath.round2(cash.openingBalance() + bank.openingBalance());
        double closing = CashFlowMath.round2(cash.closingBalance() + bank.closingBalance());
        double unexplained = CashFlowMath.unexplainedDifference(netCash, implied);

        CashFlowSection operating = new CashFlowSection(
                "Operating (indirect bridge)",
                List.of(
                        new CashFlowLine("Accrual net profit", pnl.netProfit()),
                        new CashFlowLine("Decrease/(increase) in debtors", CashFlowMath.round2(-changeAr)),
                        new CashFlowLine("Increase/(decrease) in creditors", changeAp),
                        new CashFlowLine("Decrease/(increase) in inventory", CashFlowMath.round2(-changeInv))),
                implied);

        CashFlowSection cashBank = new CashFlowSection(
                "Cash & bank movement",
                List.of(
                        new CashFlowLine("Cash + bank receipts (debit)", cashIn),
                        new CashFlowLine("Cash + bank payments (credit)", CashFlowMath.round2(-cashOut)),
                        new CashFlowLine("Net cash movement", netCash)),
                netCash);

        return new CashFlowResponse(
                fromDate,
                toDate,
                pnl.netProfit(),
                changeAr,
                changeAp,
                changeInv,
                implied,
                cashIn,
                cashOut,
                netCash,
                opening,
                closing,
                unexplained,
                List.of(operating, cashBank),
                NOTE);
    }

    private static double assetNet(List<TrialBalanceRow> tb, String code) {
        for (TrialBalanceRow row : tb) {
            if (code.equals(row.code())) {
                return FinalAccountsService.signedNet(row);
            }
        }
        return 0;
    }

    private static double liabilityNet(List<TrialBalanceRow> tb, String code) {
        for (TrialBalanceRow row : tb) {
            if (code.equals(row.code())) {
                return FinalAccountsService.signedNet(row);
            }
        }
        return 0;
    }
}
