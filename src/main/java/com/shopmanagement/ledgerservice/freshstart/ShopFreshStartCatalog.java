package com.shopmanagement.ledgerservice.freshstart;

import java.util.List;
import java.util.Set;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.shopmanagement.ledgerservice.freshstart.ShopFreshStartEngine.ChildLink;

@Component
public class ShopFreshStartCatalog {
    public String source() { return "ledgerdb"; }
    public boolean customerUsersOnly() { return false; }
    public Set<String> keep() {
        return Set.of(
                "ledger_accounts", "expense_category", "income_type", "shop_fiscal_years",
                "shop_period_locks", "shop_voucher_sequences", "shop_accounting_settings");
    }
    public Set<String> wipe() {
        return Set.of(
                "ledger_vouchers", "ledger_voucher_lines", "expense_entry", "other_income_entry",
                "bank_statement_import_batches", "bank_statement_lines");
    }
    public List<ChildLink> children() {
        return List.of(
                new ChildLink("ledger_voucher_lines", "voucher_id", "ledger_vouchers"),
                new ChildLink("bank_statement_lines", "batch_id", "bank_statement_import_batches"));
    }
    public void beforeDelete(JdbcTemplate jdbc, long tenantId, String shopId, boolean singleShopTenant) {
        Integer present = jdbc.queryForObject(
                """
                SELECT count(*) FROM information_schema.columns
                 WHERE table_schema = current_schema()
                   AND table_name = 'shop_fiscal_years'
                   AND column_name = 'opening_voucher_id'
                """,
                Integer.class);
        if (present != null && present > 0) {
            jdbc.update(
                    "UPDATE shop_fiscal_years SET opening_voucher_id = NULL WHERE shop_id = ? AND tenant_id = ?",
                    shopId, tenantId);
        }
    }
    public void afterDelete(JdbcTemplate jdbc, long tenantId, String shopId) {}
}
