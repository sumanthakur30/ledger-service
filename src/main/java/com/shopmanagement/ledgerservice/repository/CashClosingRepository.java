package com.shopmanagement.ledgerservice.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.shopmanagement.ledgerservice.model.CashClosing;

public interface CashClosingRepository extends JpaRepository<CashClosing, Long> {
    Optional<CashClosing> findByTenantIdAndShopIdAndCloseDate(Long tenantId, String shopId, LocalDate closeDate);

    List<CashClosing> findByTenantIdAndShopIdAndCloseDateBetweenOrderByCloseDateDesc(
            Long tenantId, String shopId, LocalDate from, LocalDate to);
}
