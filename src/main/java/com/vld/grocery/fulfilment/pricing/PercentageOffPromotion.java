package com.vld.grocery.fulfilment.pricing;

import com.vld.grocery.fulfilment.domain.Money;
import com.vld.grocery.fulfilment.domain.Product;

/** e.g. "20% off ground coffee". */
public record PercentageOffPromotion(String id, String sku, int percent) implements Promotion {

    public PercentageOffPromotion {
        if (percent < 1 || percent > 100) {
            throw new IllegalArgumentException("percent must be 1-100: " + percent);
        }
    }

    @Override
    public boolean appliesTo(String candidateSku) {
        return sku.equals(candidateSku);
    }

    @Override
    public Money discountFor(Product product, int quantity) {
        return product.unitPrice().times(quantity).percent(percent);
    }
}
