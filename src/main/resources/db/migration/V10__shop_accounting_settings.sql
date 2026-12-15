-- Phase 3: shop-level accounting settings — inventory valuation policy + global
-- account-map overrides. Effective map = built-in CoA defaults merged with overrides.
-- Product/category account overrides live in product-service (not here).
--
-- Money note: voucher debit/credit remain DOUBLE PRECISION (V1). Migrating core GL
-- amounts to NUMERIC is deferred to Phase 6 — not trivial/safe in this foundation phase.
-- New money-like columns elsewhere should prefer NUMERIC(14,2); this table stores
-- codes and policy enums only (no monetary amounts).

CREATE TABLE IF NOT EXISTS shop_accounting_settings (
    tenant_id BIGINT NOT NULL,
    shop_id VARCHAR(64) NOT NULL,
    inventory_valuation_method VARCHAR(16) NOT NULL DEFAULT 'WAVG',
    account_map_overrides JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_by VARCHAR(120),
    PRIMARY KEY (tenant_id, shop_id),
    CONSTRAINT chk_shop_accounting_valuation_method
        CHECK (inventory_valuation_method IN ('WAVG', 'FIFO'))
);
