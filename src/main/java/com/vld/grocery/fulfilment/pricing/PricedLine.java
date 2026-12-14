package com.vld.grocery.fulfilment.pricing;

import com.vld.grocery.fulfilment.domain.Money;
import com.vld.grocery.fulfilment.domain.Product;

/**
 * @param appliedPromotionId the promotion used, or {@code null} if none applied
 */
public record PricedLine(Product product, int quantity, Money grossPrice, Money discount, Money netPrice,
                         String appliedPromotionId) {
}
