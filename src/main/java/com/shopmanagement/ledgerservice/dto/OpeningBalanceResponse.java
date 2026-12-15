package com.shopmanagement.ledgerservice.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import com.shopmanagement.ledgerservice.model.LedgerVoucher;

/**
 * Result of posting (or returning) a go-live opening balance voucher.
 */
public record OpeningBalanceResponse(
        Long fiscalYearId,
        String fiscalYearCode,
        boolean openingTransferred,
        Long openingVoucherId,
        LocalDate voucherDate,
        BigDecimal totalDebit,
        BigDecimal totalCredit,
        LocalDateTime openingPostedAt,
        boolean alreadyPosted,
        LedgerVoucher voucher) {
}
