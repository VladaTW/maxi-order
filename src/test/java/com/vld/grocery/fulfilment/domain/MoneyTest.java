package com.vld.grocery.fulfilment.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MoneyTest {

    @Test
    @DisplayName("amounts are held to two decimal places so equal values are equal")
    void normalisesScale() {
        assertEquals(Money.of("1.5"), Money.of("1.50"));
        assertEquals("1.50", Money.of("1.5").toPlainString());
    }

    @Test
    void addsSubtractsAndMultiplies() {
        assertEquals(Money.of("3.05"), Money.of("1.65").plus(Money.of("1.40")));
        assertEquals(Money.of("0.25"), Money.of("1.65").minus(Money.of("1.40")));
        assertEquals(Money.of("4.95"), Money.of("1.65").times(3));
    }

    @Test
    @DisplayName("percentages round half-up to the penny")
    void percentageRoundsHalfUp() {
        // 15% of £1.15 = £0.1725 -> £0.17 ; 50% of £0.05 = £0.025 -> £0.03
        assertEquals(Money.of("0.17"), Money.of("1.15").percent(15));
        assertEquals(Money.of("0.03"), Money.of("0.05").percent(50));
    }

    @Test
    void comparesAmounts() {
        assertTrue(Money.of("39.99").isLessThan(Money.of("40.00")));
        assertTrue(Money.of("40.00").isGreaterThanOrEqualTo(Money.of("40")));
        assertEquals(Money.of("2.00"), Money.max(Money.of("2.00"), Money.of("1.99")));
    }

    @Test
    void rejectsNegativeAmounts() {
        assertThrows(IllegalArgumentException.class, () -> Money.of("-0.01"));
        assertThrows(IllegalArgumentException.class, () -> Money.of("1.00").minus(Money.of("2.00")));
    }
}
