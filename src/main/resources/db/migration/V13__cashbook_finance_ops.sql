-- Cashbook operations on the existing expense/income/voucher tables.
-- Additive only: existing posted vouchers and expense/income rows stay valid.

ALTER TABLE expense_entry
    ALTER COLUMN payment_mode TYPE VARCHAR(30);

ALTER TABLE other_income_entry
    ALTER COLUMN payment_mode TYPE VARCHAR(30);

ALTER TABLE expense_entry
    ADD COLUMN IF NOT EXISTS subcategory VARCHAR(120),
    ADD COLUMN IF NOT EXISTS reference_no VARCHAR(80),
    ADD COLUMN IF NOT EXISTS bill_no VARCHAR(80),
    ADD COLUMN IF NOT EXISTS notes VARCHAR(500),
    ADD COLUMN IF NOT EXISTS cheque_no VARCHAR(40),
    ADD COLUMN IF NOT EXISTS cheque_date DATE,
    ADD COLUMN IF NOT EXISTS void_reason VARCHAR(500);

ALTER TABLE other_income_entry
    ADD COLUMN IF NOT EXISTS reference_no VARCHAR(80),
    ADD COLUMN IF NOT EXISTS notes VARCHAR(500),
    ADD COLUMN IF NOT EXISTS cheque_no VARCHAR(40),
    ADD COLUMN IF NOT EXISTS cheque_date DATE,
    ADD COLUMN IF NOT EXISTS void_reason VARCHAR(500),
    ADD COLUMN IF NOT EXISTS attachment_uri VARCHAR(500);

CREATE TABLE IF NOT EXISTS cash_transfer (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    shop_id VARCHAR(64) NOT NULL,
    transfer_date DATE NOT NULL,
    from_account_code VARCHAR(40) NOT NULL,
    to_account_code VARCHAR(40) NOT NULL,
    amount NUMERIC(14, 2) NOT NULL,
    reference_no VARCHAR(80),
    narration VARCHAR(500),
    status VARCHAR(20) NOT NULL DEFAULT 'POSTED',
    voucher_id BIGINT,
    created_by VARCHAR(100),
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_cash_transfer_shop_date
    ON cash_transfer (tenant_id, shop_id, transfer_date DESC);

CREATE TABLE IF NOT EXISTS cash_closing (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    shop_id VARCHAR(64) NOT NULL,
    close_date DATE NOT NULL,
    opening_cash NUMERIC(14, 2) NOT NULL,
    cash_receipts NUMERIC(14, 2) NOT NULL,
    cash_payments NUMERIC(14, 2) NOT NULL,
    expected_cash NUMERIC(14, 2) NOT NULL,
    counted_cash NUMERIC(14, 2) NOT NULL,
    difference NUMERIC(14, 2) NOT NULL,
    remarks VARCHAR(500),
    status VARCHAR(20) NOT NULL DEFAULT 'CLOSED',
    closed_by VARCHAR(100),
    closed_at TIMESTAMP NOT NULL DEFAULT NOW(),
    reopened_by VARCHAR(100),
    reopened_at TIMESTAMP,
    reopen_reason VARCHAR(500),
    CONSTRAINT uq_cash_closing_shop_date UNIQUE (tenant_id, shop_id, close_date)
);

CREATE TABLE IF NOT EXISTS cashbook_audit_log (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    shop_id VARCHAR(64) NOT NULL,
    entity_type VARCHAR(40) NOT NULL,
    entity_id BIGINT NOT NULL,
    action VARCHAR(40) NOT NULL,
    actor VARCHAR(100),
    old_values TEXT,
    new_values TEXT,
    reason VARCHAR(500),
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_cashbook_audit_entity
    ON cashbook_audit_log (tenant_id, shop_id, entity_type, entity_id, id DESC);
