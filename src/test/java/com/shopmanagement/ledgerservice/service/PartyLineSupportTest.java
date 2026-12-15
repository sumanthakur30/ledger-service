package com.shopmanagement.ledgerservice.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

import com.shopmanagement.ledgerservice.model.LedgerVoucherLine;

class PartyLineSupportTest {

    @Test
    void tagsCustomerWhenIdPresent() {
        LedgerVoucherLine line = new LedgerVoucherLine();
        PartyLineSupport.tagCustomer(line, 42L);
        assertEquals(42L, line.getPartyId());
        assertEquals(PartyLineSupport.CUSTOMER, line.getPartyType());
    }

    @Test
    void ignoresNullOrNonPositivePartyId() {
        LedgerVoucherLine line = new LedgerVoucherLine();
        PartyLineSupport.tagSupplier(line, null);
        assertNull(line.getPartyId());
        PartyLineSupport.tagSupplier(line, 0L);
        assertNull(line.getPartyId());
        PartyLineSupport.tagSupplier(line, -1L);
        assertNull(line.getPartyId());
    }

    @Test
    void normalizeAcceptsOnlyCustomerOrSupplier() {
        assertEquals(PartyLineSupport.CUSTOMER, PartyLineSupport.normalize("customer"));
        assertEquals(PartyLineSupport.SUPPLIER, PartyLineSupport.normalize(" SUPPLIER "));
        assertNull(PartyLineSupport.normalize("VENDOR"));
        assertNull(PartyLineSupport.normalize(""));
    }
}
