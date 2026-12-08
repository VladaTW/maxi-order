package com.vld.grocery.fulfilment.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;

import static io.micrometer.common.KeyValues.of;

public class MoneyTest {
    @Test
    public void testMoneyCreation() {
        assertEquals(Money.of("1.5"), Money.of("1.50"));
    }
}
