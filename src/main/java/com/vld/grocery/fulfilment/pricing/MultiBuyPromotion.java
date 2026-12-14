package com.vld.grocery.fulfilment.pricing;

import com.vld.grocery.fulfilment.domain.Money;
import com.vld.grocery.fulfilment.domain.Product;

/**
 * "{@code groupSize} for {@code groupPrice}", e.g. 3 for £2.00. "3 for 2" is the same mechanic with
 * groupPrice = 2 x unit price. Only complete groups are discounted; the remainder is full price.
 */
public record MultiBuyPromotion(String id, String sku, int groupSize, Money groupPrice) implements Promotion {

    public MultiBuyPromotion {
        if (groupSize < 1) {
            throw new IllegalArgumentException("groupSize must be positive: " + groupSize);
        }
    }

    @Override
    public boolean appliesTo(String candidateSku) {
        return sku.equals(candidateSku);
    }

    @Override
    public Money discountFor(Product product, int quantity) {
        int groups = quantity / groupSize;
        Money fullPricePerGroup = product.unitPrice().times(groupSize);
        if (groups == 0 || !groupPrice.isLessThan(fullPricePerGroup)) {
            return Money.ZERO;
        }
        return fullPricePerGroup.minus(groupPrice).times(groups);
    }
}
