package com.clauseguard.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PiiRedactorTest {
    @Test
    void redactsIndianPanAndFormattedPhoneNumber() {
        assertEquals("PAN [REDACTED]; contact [REDACTED]",
                PiiRedactor.redact("PAN ABCDE1234F; contact +91 98765 43210"));
    }

    @Test
    void redactsAccountNumbersWithSeparators() {
        assertEquals("Account [REDACTED]",
                PiiRedactor.redact("Account 1234 5678 9012"));
    }

    @Test
    void redactsMultiplePiiTypesWithoutChangingOrdinaryText() {
        assertEquals("Paid [REDACTED] to [REDACTED] on 2025-01-02",
                PiiRedactor.redact("Paid 987-654-3210 to QWERT1234Y on 2025-01-02"));
    }

    @Test
    void leavesNonMatchingIdentifiersAndNullInputUntouched() {
        assertEquals("Reference AB1234 is not a PAN", PiiRedactor.redact("Reference AB1234 is not a PAN"));
        assertEquals(null, PiiRedactor.redact(null));
    }
}
