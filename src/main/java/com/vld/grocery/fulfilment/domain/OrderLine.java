package com.vld.grocery.fulfilment.domain;

/**
 * A line on a created order. Amounts cover only the allocated quantity, so the customer is never
 * charged for something they will not receive.
 */
public record OrderLine(String sku,
                        String productName,
                        int requestedQuantity,
                        int allocatedQuantity,
                        LineStatus status,
                        Money unitPrice,
                        Money grossPrice,
                        Money discountAmount,
                        Money netPrice,
                        String appliedPromotionId) {
}

