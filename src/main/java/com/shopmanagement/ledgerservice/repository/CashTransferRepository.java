package com.shopmanagement.ledgerservice.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.shopmanagement.ledgerservice.model.CashTransfer;

public interface CashTransferRepository extends JpaRepository<CashTransfer, Long> {
    Optional<CashTransfer> findByIdAndTenantIdAndShopId(Long id, Long tenantId, String shopId);

    List<CashTransfer> findByTenantIdAndShopIdAndTransferDateBetweenOrderByTransferDateDescIdDesc(
            Long tenantId, String shopId, LocalDate from, LocalDate to);
}
