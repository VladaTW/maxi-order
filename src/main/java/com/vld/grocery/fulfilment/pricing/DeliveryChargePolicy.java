package com.vld.grocery.fulfilment.pricing;

import com.vld.grocery.fulfilment.domain.Money;

/** Flat delivery charge, waived when discounted goods reach a threshold. */
public record DeliveryChargePolicy(Money standardCharge, Money freeDeliveryThreshold) {

    public Money chargeFor(Money goodsAfterDiscounts) {
        return goodsAfterDiscounts.isGreaterThanOrEqualTo(freeDeliveryThreshold) ? Money.ZERO : standardCharge;
    }
}
