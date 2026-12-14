package com.vld.grocery.fulfilment.inventory;

import java.util.Map;

/** Stock held against an order until it is picked or the reservation is released. */
public record Reservation(String reservationId, String orderId, Map<String, Integer> quantities) {

    public Reservation {
        quantities = Map.copyOf(quantities);
    }
}
