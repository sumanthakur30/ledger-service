package com.shopmanagement.ledgerservice.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

class GlobalAccountMapTest {

    @Test
    void defaultsIncludeCoreTradeAccounts() {
        Map<String, String> defaults = GlobalAccountMap.defaults();
        assertEquals("1200", defaults.get(GlobalAccountMap.KEY_INVENTORY));
        assertEquals("5300", defaults.get(GlobalAccountMap.KEY_COGS));
        assertEquals("4000", defaults.get(GlobalAccountMap.KEY_SALES));
        assertEquals("1100", defaults.get(GlobalAccountMap.KEY_AR));
        assertEquals("2000", defaults.get(GlobalAccountMap.KEY_AP));
        assertEquals("2210", defaults.get(GlobalAccountMap.KEY_INPUT_CGST));
        assertEquals("2110", defaults.get(GlobalAccountMap.KEY_OUTPUT_CGST));
        assertEquals("1000", defaults.get(GlobalAccountMap.KEY_CASH));
        assertEquals("1010", defaults.get(GlobalAccountMap.KEY_BANK));
    }

    @Test
    void effectiveMergesKnownOverridesOnly() {
        Map<String, String> overrides = new LinkedHashMap<>();
        overrides.put(GlobalAccountMap.KEY_SALES, "4010");
        overrides.put("unknownKey", "9999");
        overrides.put(GlobalAccountMap.KEY_COGS, "  ");

        Map<String, String> effective = GlobalAccountMap.effective(overrides);
        assertEquals("4010", effective.get(GlobalAccountMap.KEY_SALES));
        assertEquals("5300", effective.get(GlobalAccountMap.KEY_COGS));
        assertFalse(effective.containsKey("unknownKey"));
        assertEquals("1200", effective.get(GlobalAccountMap.KEY_INVENTORY));
    }

    @Test
    void sanitizeOverridesDropsUnknownAndBlank() {
        Map<String, String> overrides = new LinkedHashMap<>();
        overrides.put(GlobalAccountMap.KEY_INVENTORY, "1210");
        overrides.put("bogus", "1");
        overrides.put(GlobalAccountMap.KEY_AR, null);

        Map<String, String> cleaned = GlobalAccountMap.sanitizeOverrides(overrides);
        assertEquals(1, cleaned.size());
        assertEquals("1210", cleaned.get(GlobalAccountMap.KEY_INVENTORY));
        assertTrue(GlobalAccountMap.KNOWN_KEYS.contains(GlobalAccountMap.KEY_INVENTORY));
    }
}
