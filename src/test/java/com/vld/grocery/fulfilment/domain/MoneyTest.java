package com.vld.grocery.fulfilment.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;

import static com.vld.grocery.fulfilment.domain.Money.of;

public class MoneyTest {
    @Test
    public void testMoneyCreation() {
        assertEquals(Money.of("1.5"), Money.of("1.50"));
    }

    @Test
    public void testMoneyHashCode() {
        assertEquals(of("1.5"), of("1.50"));
    }

    @Test
    public void testAddingMoney() {
        Money money1 = Money.of("2.00");
        Money money2 = Money.of("3.00");
        Money sum = Money.of("5.00");
        assertEquals(sum, money1.plus(money2));
    }

    @Test
    public void testAddingMoneyWithDifferentScales() {
        Money money1 = Money.of("2.0");
        Money money2 = Money.of("3.00");
        Money sum = Money.of("5.00");
        assertEquals(sum, money1.plus(money2));
    }

    @Test
    public void testSubtractingMoney() {
        Money money1 = Money.of("5.00");
        Money money2 = Money.of("3.00");
        Money difference = Money.of("2.00");
        assertEquals(difference, money1.minus(money2));
    }

    @Test
    public void testMoneyMultiplication() {
        Money money = Money.of("2.00");
        Money product = Money.of("6.00");
        assertEquals(product, money.times(3));
    }


    @Test
    public void testMoneyDivision() {
        Money money = Money.of("6.00");
        Money quotient = Money.of("2.00");
        assertEquals(quotient, money.divide(3));
    }

}
