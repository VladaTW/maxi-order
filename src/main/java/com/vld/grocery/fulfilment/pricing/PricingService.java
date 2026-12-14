package com.vld.grocery.fulfilment.pricing;

import com.vld.grocery.fulfilment.domain.Money;

import java.util.ArrayList;
import java.util.List;

/**
 * Prices allocated lines. Rules:
 * <ul>
 *   <li>each line gets at most one promotion: the one worth most to the customer (no stacking);</li>
 *   <li>a discount never exceeds the line's gross value;</li>
 *   <li>delivery is charged on goods value after discounts.</li>
 * </ul>
 */
public final class PricingService {

    private final List<Promotion> promotions;
    private final DeliveryChargePolicy deliveryPolicy;

    public PricingService(List<Promotion> promotions, DeliveryChargePolicy deliveryPolicy) {
        this.promotions = List.copyOf(promotions);
        this.deliveryPolicy = deliveryPolicy;
    }

    public PricedOrder price(List<LineToPrice> lines) {
        List<PricedLine> priced = new ArrayList<>();
        Money subtotal = Money.ZERO;
        Money discounts = Money.ZERO;
        for (LineToPrice line : lines) {
            PricedLine p = priceLine(line);
            priced.add(p);
            subtotal = subtotal.plus(p.grossPrice());
            discounts = discounts.plus(p.discount());
        }
        Money goods = subtotal.minus(discounts);
        Money delivery = deliveryPolicy.chargeFor(goods);
        return new PricedOrder(priced, subtotal, discounts, delivery, goods.plus(delivery));
    }

    private PricedLine priceLine(LineToPrice line) {
        Money gross = line.product().unitPrice().times(line.quantity());
        Money bestDiscount = Money.ZERO;
        String bestPromotion = null;
        for (Promotion promotion : promotions) {
            if (!promotion.appliesTo(line.product().sku())) {
                continue;
            }
            Money discount = Money.min(promotion.discountFor(line.product(), line.quantity()), gross);
            if (bestDiscount.isLessThan(discount)) {
                bestDiscount = discount;
                bestPromotion = promotion.id();
            }
        }
        return new PricedLine(line.product(), line.quantity(), gross, bestDiscount, gross.minus(bestDiscount), bestPromotion);
    }
}
