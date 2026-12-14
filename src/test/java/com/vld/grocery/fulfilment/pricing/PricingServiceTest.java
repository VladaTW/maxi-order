package com.vld.grocery.fulfilment.pricing;

import com.vld.grocery.fulfilment.domain.Money;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.vld.grocery.fulfilment.Fixtures.BANANAS;
import static com.vld.grocery.fulfilment.Fixtures.BREAD;
import static com.vld.grocery.fulfilment.Fixtures.COFFEE;
import static com.vld.grocery.fulfilment.Fixtures.MILK;
import static com.vld.grocery.fulfilment.Fixtures.WINE;
import static com.vld.grocery.fulfilment.Fixtures.deliveryPolicy;
import static com.vld.grocery.fulfilment.Fixtures.promotions;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PricingServiceTest {

    private final PricingService pricing = new PricingService(promotions(), deliveryPolicy());

    @Test
    void pricesLinesWithoutPromotionsAtUnitPriceTimesQuantity() {
        PricedOrder priced = pricing.price(List.of(new LineToPrice(MILK, 2), new LineToPrice(BREAD, 1)));

        PricedLine milk = priced.lines().get(0);
        assertEquals(Money.of("3.30"), milk.grossPrice());
        assertEquals(Money.ZERO, milk.discount());
        assertEquals(Money.of("3.30"), milk.netPrice());
        assertNull(milk.appliedPromotionId());

        assertEquals(Money.of("4.70"), priced.subtotal());
        assertEquals(Money.ZERO, priced.discountTotal());
    }

    @Test
    void appliesPercentageOffPromotion() {
        PricedLine coffee = pricing.price(List.of(new LineToPrice(COFFEE, 2))).lines().get(0);

        assertEquals(Money.of("9.00"), coffee.grossPrice());
        assertEquals(Money.of("1.80"), coffee.discount());
        assertEquals(Money.of("7.20"), coffee.netPrice());
        assertEquals("PROMO-COFFEE-20", coffee.appliedPromotionId());
    }

    @Test
    @DisplayName("multi-buy discounts each complete group and charges the remainder at full price")
    void appliesMultiBuyToCompleteGroupsOnly() {
        // 7 bananas: two groups of 3 at £2.00 + 1 at £0.95 = £4.95 ; grossPrice £6.65 ; discount £1.70
        PricedLine bananas = pricing.price(List.of(new LineToPrice(BANANAS, 7))).lines().get(0);

        assertEquals(Money.of("6.65"), bananas.grossPrice());
        assertEquals(Money.of("1.70"), bananas.discount());
        assertEquals(Money.of("4.95"), bananas.netPrice());
    }

    @Test
    void multiBuyDoesNothingBelowGroupSize() {
        PricedLine bananas = pricing.price(List.of(new LineToPrice(BANANAS, 2))).lines().get(0);
        assertEquals(Money.ZERO, bananas.discount());
        assertNull(bananas.appliedPromotionId());
    }

    @Test
    @DisplayName("when several promotions apply, the one best for the customer wins (no stacking)")
    void picksBestSinglePromotion() {
        var service = new PricingService(List.of(
                new PercentageOffPromotion("MILK-10", MILK.sku(), 10),      // 4 x 1.65 = 6.60 -> 0.66 off
                new MultiBuyPromotion("MILK-2FOR3", MILK.sku(), 2, Money.of("3.00"))), // 2 groups x 0.30 = 0.60 off
                deliveryPolicy());

        PricedLine milk = service.price(List.of(new LineToPrice(MILK, 4))).lines().get(0);

        assertEquals(Money.of("0.66"), milk.discount());
        assertEquals("MILK-10", milk.appliedPromotionId());
    }

    @Test
    @DisplayName("a promotion can never make a line cost less than zero")
    void discountIsCappedAtGross() {
        var silly = new PricingService(List.of(new MultiBuyPromotion("FREE", BREAD.sku(), 1, Money.ZERO)), deliveryPolicy());
        PricedLine bread = silly.price(List.of(new LineToPrice(BREAD, 2))).lines().get(0);
        assertEquals(Money.ZERO, bread.netPrice());
    }

    @Test
    void chargesDeliveryBelowThreshold() {
        PricedOrder priced = pricing.price(List.of(new LineToPrice(WINE, 4))); // £32.00

        assertEquals(Money.of("4.50"), priced.deliveryCharge());
        assertEquals(Money.of("36.50"), priced.total());
    }

    @Test
    @DisplayName("delivery is free once discounted goods reach the threshold")
    void freeDeliveryAtThreshold() {
        PricedOrder priced = pricing.price(List.of(new LineToPrice(WINE, 5))); // £40.00
        assertEquals(Money.ZERO, priced.deliveryCharge());
        assertEquals(Money.of("40.00"), priced.total());
    }

    @Test
    @DisplayName("the delivery threshold is tested against goods after discounts")
    void thresholdUsesDiscountedGoods() {
        // Wine 4 x £8.00 + coffee 2 x £4.50 = £41.00 grossPrice; 20% off coffee = £1.80; £39.20 netPrice -> delivery charged
        PricedOrder priced = pricing.price(List.of(new LineToPrice(WINE, 4), new LineToPrice(COFFEE, 2)));

        assertEquals(Money.of("41.00"), priced.subtotal());
        assertEquals(Money.of("1.80"), priced.discountTotal());
        assertEquals(Money.of("4.50"), priced.deliveryCharge());
        assertEquals(Money.of("43.70"), priced.total());
    }
}
