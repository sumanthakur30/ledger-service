package com.shopmanagement.ledgerservice.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CashFlowMathTest {

    @Test
    void impliedOperatingCashAppliesWorkingCapitalSigns() {
        // profit 100, AR up 20 (use), AP up 10 (source), stock up 5 (use) → 100-20+10-5 = 85
        assertEquals(85.0, CashFlowMath.impliedOperatingCash(100, 20, 10, 5), 0.001);
    }

    @Test
    void unexplainedDifferenceSurfacesGapWithoutPlugging() {
        assertEquals(15.0, CashFlowMath.unexplainedDifference(100, 85), 0.001);
        assertEquals(-5.0, CashFlowMath.unexplainedDifference(80, 85), 0.001);
    }
}
