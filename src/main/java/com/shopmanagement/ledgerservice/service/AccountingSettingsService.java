package com.shopmanagement.ledgerservice.service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shopmanagement.ledgerservice.dto.AccountingSettingsResponse;
import com.shopmanagement.ledgerservice.dto.UpdateAccountingSettingsRequest;
import com.shopmanagement.ledgerservice.filter.RequestIdFilter;
import com.shopmanagement.ledgerservice.model.ShopAccountingSettings;
import com.shopmanagement.ledgerservice.repository.ShopAccountingSettingsRepository;

/**
 * Shop-level accounting policy: inventory valuation method + overridable global account map.
 * Product/category overrides are owned by product-service; callers resolve product → category →
 * {@link #effectiveAccountMap()}.
 */
@Service
public class AccountingSettingsService {

    public static final String VALUATION_WAVG = "WAVG";
    public static final String VALUATION_FIFO = "FIFO";

    private static final Set<String> VALUATION_METHODS = Set.of(VALUATION_WAVG, VALUATION_FIFO);

    private final ShopAccountingSettingsRepository repository;

    public AccountingSettingsService(ShopAccountingSettingsRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public AccountingSettingsResponse getSettings() {
        requireFinanceAccess();
        ShopAccountingSettings row = findOrNull();
        String method = row != null && row.getInventoryValuationMethod() != null
                ? row.getInventoryValuationMethod()
                : VALUATION_WAVG;
        Map<String, String> overrides = row != null && row.getAccountMapOverrides() != null
                ? new LinkedHashMap<>(row.getAccountMapOverrides())
                : new LinkedHashMap<>();
        return new AccountingSettingsResponse(method, GlobalAccountMap.effective(overrides), overrides);
    }

    /**
     * Effective global account map for this shop (defaults ∪ overrides).
     * Intended for product-service and posting callers; does not require MANAGE_FINANCE
     * so integration services can resolve codes with department permissions.
     */
    @Transactional(readOnly = true)
    public Map<String, String> effectiveAccountMap() {
        requireTenantShop();
        ShopAccountingSettings row = findOrNull();
        Map<String, String> overrides = row != null ? row.getAccountMapOverrides() : null;
        return GlobalAccountMap.effective(overrides);
    }

    @Transactional
    public AccountingSettingsResponse update(UpdateAccountingSettingsRequest request) {
        requireFinanceAccess();
        if (request == null) {
            throw new IllegalArgumentException("request body is required");
        }
        Long tenantId = requireTenantId();
        String shopId = requireShopId();
        ShopAccountingSettings row = repository.findByTenantIdAndShopId(tenantId, shopId)
                .orElseGet(() -> {
                    ShopAccountingSettings created = new ShopAccountingSettings();
                    created.setTenantId(tenantId);
                    created.setShopId(shopId);
                    created.setInventoryValuationMethod(VALUATION_WAVG);
                    created.setAccountMapOverrides(new LinkedHashMap<>());
                    created.setCreatedAt(LocalDateTime.now());
                    return created;
                });

        if (request.getInventoryValuationMethod() != null) {
            String method = request.getInventoryValuationMethod().trim().toUpperCase(Locale.ROOT);
            if (!VALUATION_METHODS.contains(method)) {
                throw new IllegalArgumentException(
                        "inventoryValuationMethod must be WAVG or FIFO");
            }
            row.setInventoryValuationMethod(method);
        }
        if (request.getAccountMapOverrides() != null) {
            row.setAccountMapOverrides(GlobalAccountMap.sanitizeOverrides(request.getAccountMapOverrides()));
        }

        row.setUpdatedAt(LocalDateTime.now());
        row.setUpdatedBy(RequestIdFilter.getCurrentRole());
        ShopAccountingSettings saved = repository.save(row);
        Map<String, String> overrides = saved.getAccountMapOverrides() != null
                ? new LinkedHashMap<>(saved.getAccountMapOverrides())
                : new LinkedHashMap<>();
        return new AccountingSettingsResponse(
                saved.getInventoryValuationMethod(),
                GlobalAccountMap.effective(overrides),
                overrides);
    }

    private ShopAccountingSettings findOrNull() {
        return repository.findByTenantIdAndShopId(requireTenantId(), requireShopId()).orElse(null);
    }

    private void requireTenantShop() {
        requireTenantId();
        requireShopId();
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

    private void requireFinanceAccess() {
        String role = RequestIdFilter.getCurrentRole();
        if ("SUPER_ADMIN".equals(role) || "SHOP_OWNER".equals(role) || "TRADE_ACCOUNTANT".equals(role)) {
            return;
        }
        var perms = RequestIdFilter.getCurrentPermissions();
        if (perms.contains("MANAGE_ORDERS") || perms.contains("MANAGE_FINANCE")) {
            return;
        }
        throw new SecurityException("Forbidden: missing permission MANAGE_FINANCE");
    }
}
