package com.shopmanagement.ledgerservice.service;

import java.time.LocalDate;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shopmanagement.ledgerservice.repository.CashClosingRepository;

@Service
public class CashClosingGuard {

    private final CashClosingRepository closingRepository;

    public CashClosingGuard(CashClosingRepository closingRepository) {
        this.closingRepository = closingRepository;
    }

    @Transactional(readOnly = true)
    public void assertOpen(LocalDate date) {
        if (date == null) {
            return;
        }
        closingRepository
                .findByTenantIdAndShopIdAndCloseDate(
                        FinanceAccess.requireTenantId(), FinanceAccess.requireShopId(), date)
                .filter(row -> "CLOSED".equalsIgnoreCase(row.getStatus()))
                .ifPresent(row -> {
                    throw new IllegalArgumentException(
                            "Cash for " + date + " is closed. Reopen the day before changing cashbook entries.");
                });
    }
}
