package com.vld.grocery.fulfilment.domain;

import java.time.Instant;
import java.util.List;

/**
 * An order as created by the fulfilment service. Immutable: a later state change (picked, dispatched,
 * cancelled) would produce a new version, ideally from an event.
 *
 * @param reservationId stock reservation backing this order; {@code null} unless the order was accepted
 * @param issues        human-readable reasons for rejection, failure or shortages
 */
public record Order(String orderId,
                    String idempotencyKey,
                    String customerId,
                    OrderStatus status,
                    List<OrderLine> lines,
                    DeliveryDetails delivery,
                    Money subtotal,
                    Money discountTotal,
                    Money deliveryCharge,
                    Money total,
                    String reservationId,
                    List<String> issues,
                    Instant createdAt) {

    public Order {
        lines = List.copyOf(lines);
        issues = List.copyOf(issues);
    }
}
