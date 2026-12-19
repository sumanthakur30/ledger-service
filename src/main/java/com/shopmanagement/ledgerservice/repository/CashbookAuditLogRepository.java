package com.shopmanagement.ledgerservice.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.shopmanagement.ledgerservice.model.CashbookAuditLog;

public interface CashbookAuditLogRepository extends JpaRepository<CashbookAuditLog, Long> {
    List<CashbookAuditLog> findByTenantIdAndShopIdAndEntityTypeAndEntityIdOrderByIdDesc(
            Long tenantId, String shopId, String entityType, Long entityId);
}
