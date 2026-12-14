package com.vld.grocery.fulfilment.inventory;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Thread-safe in-memory stock. A single lock keeps reserve all-or-nothing; a database-backed version
 * would use a conditional update per SKU in one transaction
 * ({@code UPDATE stock SET available = available - ? WHERE sku = ? AND available >= ?}).
 */
public final class InMemoryInventory implements InventoryService {

    private final Map<String, Integer> available = new HashMap<>();
    private final Map<String, Reservation> reservations = new HashMap<>();

    public InMemoryInventory(Map<String, Integer> initialStock) {
        available.putAll(initialStock);
    }

    @Override
    public synchronized int availableQuantity(String sku) {
        return available.getOrDefault(sku, 0);
    }

    @Override
    public synchronized Reservation reserve(String orderId, Map<String, Integer> quantities) {
        for (Map.Entry<String, Integer> e : quantities.entrySet()) {
            int free = available.getOrDefault(e.getKey(), 0);
            if (e.getValue() > free) {
                throw new InsufficientStockException(e.getKey(), e.getValue(), free);
            }
        }
        quantities.forEach((sku, qty) -> available.merge(sku, -qty, Integer::sum));
        Reservation reservation = new Reservation("RES-" + UUID.randomUUID(), orderId, quantities);
        reservations.put(reservation.reservationId(), reservation);
        return reservation;
    }

    @Override
    public synchronized void release(String reservationId) {
        Reservation reservation = reservations.remove(reservationId);
        if (reservation != null) {
            reservation.quantities().forEach((sku, qty) -> available.merge(sku, qty, Integer::sum));
        }
    }
}
