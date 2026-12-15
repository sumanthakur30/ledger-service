package com.shopmanagement.ledgerservice.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shopmanagement.ledgerservice.dto.DayBookResponse;
import com.shopmanagement.ledgerservice.dto.DayBookResponse.DayBookLine;
import com.shopmanagement.ledgerservice.dto.DayBookResponse.DayBookVoucher;
import com.shopmanagement.ledgerservice.filter.RequestIdFilter;
import com.shopmanagement.ledgerservice.model.LedgerAccount;
import com.shopmanagement.ledgerservice.model.LedgerVoucher;
import com.shopmanagement.ledgerservice.model.LedgerVoucherLine;
import com.shopmanagement.ledgerservice.repository.LedgerAccountRepository;
import com.shopmanagement.ledgerservice.repository.LedgerVoucherRepository;

/** Day book — all POSTED vouchers for one calendar day. */
@Service
public class DayBookService {

    private static final String NOTE =
            "Day book lists every POSTED voucher dated on the selected day with lines. "
                    + "Draft vouchers are excluded.";

    private final LedgerVoucherRepository voucherRepository;
    private final LedgerAccountRepository accountRepository;

    public DayBookService(
            LedgerVoucherRepository voucherRepository,
            LedgerAccountRepository accountRepository) {
        this.voucherRepository = voucherRepository;
        this.accountRepository = accountRepository;
    }

    @Transactional(readOnly = true)
    public DayBookResponse dayBook(LocalDate date) {
        requireAccess();
        LocalDate day = date != null ? date : LocalDate.now();
        Long tenantId = requireTenantId();
        String shopId = requireShopId();

        Map<Long, LedgerAccount> accounts = new HashMap<>();
        for (LedgerAccount account : accountRepository.findByTenantIdAndShopIdOrderByCodeAsc(tenantId, shopId)) {
            accounts.put(account.getId(), account);
        }

        List<LedgerVoucher> vouchers = new ArrayList<>(
                voucherRepository.search(tenantId, shopId, day, day, ""));
        vouchers.sort(Comparator
                .comparing(LedgerVoucher::getVoucherNumber, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(LedgerVoucher::getId, Comparator.nullsLast(Comparator.naturalOrder())));

        List<DayBookVoucher> out = new ArrayList<>();
        double totalDebit = 0;
        double totalCredit = 0;
        for (LedgerVoucher voucher : vouchers) {
            if (!"POSTED".equalsIgnoreCase(voucher.getStatus()) || voucher.getLines() == null) {
                continue;
            }
            List<DayBookLine> lines = new ArrayList<>();
            for (LedgerVoucherLine line : voucher.getLines()) {
                LedgerAccount account = accounts.get(line.getAccountId());
                lines.add(new DayBookLine(
                        line.getId(),
                        line.getAccountId(),
                        account != null ? account.getCode() : null,
                        account != null ? account.getName() : null,
                        line.getLineNarration(),
                        line.getPartyId(),
                        line.getPartyType(),
                        round2(safe(line.getDebit())),
                        round2(safe(line.getCredit()))));
            }
            double vd = round2(safe(voucher.getTotalDebit()));
            double vc = round2(safe(voucher.getTotalCredit()));
            totalDebit = round2(totalDebit + vd);
            totalCredit = round2(totalCredit + vc);
            out.add(new DayBookVoucher(
                    voucher.getId(),
                    voucher.getVoucherNumber(),
                    voucher.getVoucherType(),
                    voucher.getNarration(),
                    voucher.getSourceType(),
                    voucher.getSourceId(),
                    vd,
                    vc,
                    lines));
        }

        return new DayBookResponse(day, out.size(), totalDebit, totalCredit, out, NOTE);
    }

    private static double safe(Double value) {
        return value == null ? 0.0 : value;
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private Long requireTenantId() {
        Long tenantId = RequestIdFilter.getCurrentTenantId();
        if (tenantId == null) {
            throw new IllegalStateException("Missing tenant context");
        }
        return tenantId;
    }

    private String requireShopId() {
        String shopId = RequestIdFilter.getCurrentShopId();
        if (shopId == null || shopId.isBlank()) {
            throw new IllegalStateException("Missing shop context");
        }
        return shopId;
    }

    private void requireAccess() {
        String role = RequestIdFilter.getCurrentRole();
        if (role != null) {
            String r = role.trim().toUpperCase(Locale.ROOT);
            if ("SUPER_ADMIN".equals(r) || "SHOP_OWNER".equals(r) || "TRADE_ACCOUNTANT".equals(r)) {
                return;
            }
        }
        var perms = RequestIdFilter.getCurrentPermissions();
        if (perms.contains("MANAGE_ORDERS") || perms.contains("PROCUREMENT_FINANCE")
                || perms.contains("MANAGE_FINANCE")) {
            return;
        }
        throw new SecurityException("Forbidden: missing permission MANAGE_ORDERS");
    }
}
