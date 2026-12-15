package com.shopmanagement.ledgerservice.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.shopmanagement.ledgerservice.model.ShopAccountingSettings;
import com.shopmanagement.ledgerservice.model.ShopPeriodLockId;

public interface ShopAccountingSettingsRepository extends JpaRepository<ShopAccountingSettings, ShopPeriodLockId> {
    Optional<ShopAccountingSettings> findByTenantIdAndShopId(Long tenantId, String shopId);
}
