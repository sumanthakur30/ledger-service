-- Phase 5: party sub-ledger dimensions on voucher lines (nullable / backward compatible).
-- Integration posters tag AR (1100) / AP (2000) lines with party_id + party_type
-- (CUSTOMER | SUPPLIER). Historical lines remain null until backfill (out of scope).
-- Money columns stay DOUBLE PRECISION (Phase 6 NUMERIC migration).

ALTER TABLE ledger_voucher_lines
    ADD COLUMN IF NOT EXISTS party_id BIGINT,
    ADD COLUMN IF NOT EXISTS party_type VARCHAR(20);

ALTER TABLE ledger_voucher_lines
    DROP CONSTRAINT IF EXISTS chk_ledger_voucher_line_party_type;

ALTER TABLE ledger_voucher_lines
    ADD CONSTRAINT chk_ledger_voucher_line_party_type
        CHECK (party_type IS NULL OR party_type IN ('CUSTOMER', 'SUPPLIER'));

CREATE INDEX IF NOT EXISTS idx_ledger_voucher_lines_party
    ON ledger_voucher_lines (party_type, party_id)
    WHERE party_id IS NOT NULL;
