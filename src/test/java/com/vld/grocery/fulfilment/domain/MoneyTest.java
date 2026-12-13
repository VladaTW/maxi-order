package com.vld.grocery.fulfilment.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static com.vld.grocery.fulfilment.domain.Money.of;

public class MoneyTest {
    @Test
    @DisplayName("Money.of should create Money instances that are equal for equivalent amounts, regardless of scale")
    void testMoneyCreation() {
        assertEquals(Money.of("1.5"), Money.of("1.50"));
    }

    @Test
    @DisplayName("Money.plus() should add two Money instances correctly")
    void testAddingMoney() {
        Money money1 = Money.of("2.00");
        Money money2 = Money.of("3.00");
        Money sum = Money.of("5.00");
        assertEquals(sum, money1.plus(money2));
    }

    @Test
    @DisplayName("Money.plus() should add two Money instances with different scales correctly")
    void testAddingMoneyWithDifferentScales() {
        Money money1 = Money.of("2.0");
        Money money2 = Money.of("3.00");
        Money sum = Money.of("5.00");
        assertEquals(sum, money1.plus(money2));
    }

    @Test
    void testSubtractingMoney() {
        Money money1 = Money.of("5.00");
        Money money2 = Money.of("3.00");
        Money difference = Money.of("2.00");
        assertEquals(difference, money1.minus(money2));
    }

    @Test
    void testMoneyMultiplication() {
        Money money = Money.of("2.00");
        Money product = Money.of("6.00");
        assertEquals(product, money.times(3));
    }

//    15% of £1.15 is £0.17
    @Test
    void testPercentageCalculation() {
        // 15% of £1.15 = £0.1725 -> £0.17 ; 50% of £0.05 = £0.025 -> £0.03
        assertEquals(Money.of("0.17"), Money.of("1.15").percent(15));
    }
}
