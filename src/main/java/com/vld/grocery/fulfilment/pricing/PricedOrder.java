package com.vld.grocery.fulfilment.pricing;

import com.vld.grocery.fulfilment.domain.Money;

import java.util.List;

/** @param subtotal grossPrice goods value before discounts */
public record PricedOrder(List<PricedLine> lines, Money subtotal, Money discountTotal, Money deliveryCharge, Money total) {

    public PricedOrder {
        lines = List.copyOf(lines);
    }
}
