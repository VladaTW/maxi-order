package com.vld.grocery.fulfilment.pricing;

import com.vld .grocery.fulfilment.domain.Money;
import com.vld.grocery.fulfilment.domain.Product;

/**
 * A line-level promotion. New mechanics (bundles across SKUs, loyalty prices, coupons) are new
 * implementations; the pricing service does not change.
 */
public interface Promotion {

    String id();

    boolean appliesTo(String sku);

    /** Discount this promotion gives for {@code quantity} of {@code product}; {@link Money#ZERO} if none. */
    Money discountFor(Product product, int quantity);
}
