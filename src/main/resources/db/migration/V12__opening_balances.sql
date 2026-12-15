-- Phase 6: go-live opening balances on fiscal years.
-- opening_transferred previously meant only "FY close ran". It now also means
-- a dedicated OPENING voucher was posted for go-live (see OpeningBalanceService).
--
-- Money: new OB summary columns use NUMERIC(14,2). Core voucher debit/credit
-- remain DOUBLE PRECISION (V1) — migrating every poster / TB / bank recon path
-- is deferred; prefer NUMERIC on any further new monetary columns.

ALTER TABLE shop_fiscal_years
    ADD COLUMN IF NOT EXISTS opening_voucher_id BIGINT,
    ADD COLUMN IF NOT EXISTS opening_total_debit NUMERIC(14, 2),
    ADD COLUMN IF NOT EXISTS opening_total_credit NUMERIC(14, 2),
    ADD COLUMN IF NOT EXISTS opening_posted_at TIMESTAMP;
