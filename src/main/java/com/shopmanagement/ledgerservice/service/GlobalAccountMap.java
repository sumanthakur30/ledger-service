package com.shopmanagement.ledgerservice.service;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Stable settings keys for the shop-global default GL account map.
 * Priority elsewhere: product → category → these global defaults.
 * Codes align with {@link ChartOfAccountsService} system seed.
 */
public final class GlobalAccountMap {

    public static final String KEY_CASH = "cash";
    public static final String KEY_BANK = "bank";
    public static final String KEY_AR = "ar";
    public static final String KEY_INVENTORY = "inventory";
    public static final String KEY_AP = "ap";
    public static final String KEY_GST_PAYABLE = "gstPayable";
    public static final String KEY_OUTPUT_CGST = "outputCgst";
    public static final String KEY_OUTPUT_SGST = "outputSgst";
    public static final String KEY_OUTPUT_IGST = "outputIgst";
    public static final String KEY_GST_INPUT_CREDIT = "gstInputCredit";
    public static final String KEY_INPUT_CGST = "inputCgst";
    public static final String KEY_INPUT_SGST = "inputSgst";
    public static final String KEY_INPUT_IGST = "inputIgst";
    public static final String KEY_TDS_PAYABLE = "tdsPayable";
    public static final String KEY_CAPITAL = "capital";
    public static final String KEY_RETAINED_EARNINGS = "retainedEarnings";
    public static final String KEY_SALES = "sales";
    public static final String KEY_INTEREST_INCOME = "interestIncome";
    public static final String KEY_PURCHASE = "purchase";
    public static final String KEY_FREIGHT = "freight";
    public static final String KEY_DISCOUNT_ALLOWED = "discountAllowed";
    public static final String KEY_COGS = "cogs";
    public static final String KEY_STOCK_WRITE_OFF = "stockWriteOff";
    public static final String KEY_CC_EXPENSE = "ccExpense";
    public static final String KEY_PROMOTION_EXPENSE = "promotionExpense";

    private static final Map<String, String> DEFAULTS;

    static {
        Map<String, String> m = new LinkedHashMap<>();
        m.put(KEY_CASH, "1000");
        m.put(KEY_BANK, "1010");
        m.put(KEY_AR, "1100");
        m.put(KEY_INVENTORY, "1200");
        m.put(KEY_AP, "2000");
        m.put(KEY_GST_PAYABLE, "2100");
        m.put(KEY_OUTPUT_CGST, "2110");
        m.put(KEY_OUTPUT_SGST, "2120");
        m.put(KEY_OUTPUT_IGST, "2130");
        m.put(KEY_GST_INPUT_CREDIT, "2200");
        m.put(KEY_INPUT_CGST, "2210");
        m.put(KEY_INPUT_SGST, "2220");
        m.put(KEY_INPUT_IGST, "2230");
        m.put(KEY_TDS_PAYABLE, "2300");
        m.put(KEY_CAPITAL, "3000");
        m.put(KEY_RETAINED_EARNINGS, "3100");
        m.put(KEY_SALES, "4000");
        m.put(KEY_INTEREST_INCOME, "4100");
        m.put(KEY_PURCHASE, "5000");
        m.put(KEY_FREIGHT, "5100");
        m.put(KEY_DISCOUNT_ALLOWED, "5200");
        m.put(KEY_COGS, "5300");
        m.put(KEY_STOCK_WRITE_OFF, "5400");
        m.put(KEY_CC_EXPENSE, "5500");
        m.put(KEY_PROMOTION_EXPENSE, "5600");
        DEFAULTS = Collections.unmodifiableMap(m);
    }

    public static final Set<String> KNOWN_KEYS = DEFAULTS.keySet();

    private GlobalAccountMap() {
    }

    /** Built-in system defaults (immutable copy order preserved). */
    public static Map<String, String> defaults() {
        return DEFAULTS;
    }

    /**
     * Merge shop overrides onto defaults. Unknown keys and blank codes are ignored.
     * Override values are trimmed and upper-cased like CoA codes.
     */
    public static Map<String, String> effective(Map<String, String> overrides) {
        Map<String, String> out = new LinkedHashMap<>(DEFAULTS);
        if (overrides == null || overrides.isEmpty()) {
            return out;
        }
        for (Map.Entry<String, String> e : overrides.entrySet()) {
            if (e.getKey() == null || !KNOWN_KEYS.contains(e.getKey())) {
                continue;
            }
            if (e.getValue() == null || e.getValue().isBlank()) {
                continue;
            }
            out.put(e.getKey(), e.getValue().trim().toUpperCase(Locale.ROOT));
        }
        return out;
    }

    /** Keep only known keys with non-blank codes; normalize codes. */
    public static Map<String, String> sanitizeOverrides(Map<String, String> overrides) {
        Map<String, String> out = new LinkedHashMap<>();
        if (overrides == null) {
            return out;
        }
        for (Map.Entry<String, String> e : overrides.entrySet()) {
            if (e.getKey() == null || !KNOWN_KEYS.contains(e.getKey())) {
                continue;
            }
            if (e.getValue() == null || e.getValue().isBlank()) {
                continue;
            }
            out.put(e.getKey(), e.getValue().trim().toUpperCase(Locale.ROOT));
        }
        return out;
    }
}
