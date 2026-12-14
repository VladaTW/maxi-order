package com.vld.grocery.fulfilment.domain;

import java.util.List;

/**
 * An incoming order exactly as submitted (from REST, a Kafka message, ...).
 *
 * @param idempotencyKey        optional client-supplied key; resubmissions with the same key return the original order
 * @param allowPartialFulfilment the customer accepts the order going ahead with some items short or missing
 */
public record OrderRequest(String idempotencyKey,
                           String customerId,
                           List<OrderLineRequest> lines,
                           DeliveryDetails delivery,
                           boolean allowPartialFulfilment) {

    public OrderRequest {
        lines = lines == null ? List.of() : List.copyOf(lines);
    }
}
