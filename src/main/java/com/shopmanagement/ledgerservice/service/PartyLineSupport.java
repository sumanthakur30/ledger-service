package com.shopmanagement.ledgerservice.service;

import java.util.Locale;

import com.shopmanagement.ledgerservice.model.LedgerVoucherLine;

/**
 * Tags AR/AP voucher lines with party sub-ledger dimensions.
 * Null / non-positive party ids are ignored (backward compatible).
 */
public final class PartyLineSupport {

    public static final String CUSTOMER = "CUSTOMER";
    public static final String SUPPLIER = "SUPPLIER";

    private PartyLineSupport() {
    }

    public static void tagCustomer(LedgerVoucherLine line, Long customerId) {
        tag(line, customerId, CUSTOMER);
    }

    public static void tagSupplier(LedgerVoucherLine line, Long supplierId) {
        tag(line, supplierId, SUPPLIER);
    }

    public static void tag(LedgerVoucherLine line, Long partyId, String partyType) {
        if (line == null || partyId == null || partyId <= 0) {
            return;
        }
        String type = normalize(partyType);
        if (type == null) {
            return;
        }
        line.setPartyId(partyId);
        line.setPartyType(type);
    }

    /** @return CUSTOMER / SUPPLIER, or null if blank/unknown */
    public static String normalize(String partyType) {
        if (partyType == null || partyType.isBlank()) {
            return null;
        }
        String t = partyType.trim().toUpperCase(Locale.ROOT);
        if (CUSTOMER.equals(t) || SUPPLIER.equals(t)) {
            return t;
        }
        return null;
    }

    public static boolean isCustomer(String partyType) {
        return CUSTOMER.equals(normalize(partyType));
    }

    public static boolean isSupplier(String partyType) {
        return SUPPLIER.equals(normalize(partyType));
    }
}
