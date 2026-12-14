package com.vld.grocery.fulfilment.inventory;

import java.util.Map;

/**
 * Port to the stock system (WMS / store stock / a separate inventory microservice).
 * Implementations must make {@link #reserve} all-or-nothing and {@link #release} idempotent.
 */
public interface InventoryService {

    /**
     * Quantity currently free to reserve. May be slightly stale (cache, replica), which is why
     * {@link #reserve} must re-check.
     *
     * @throws InventoryUnavailableException if the stock system cannot be reached
     */
    int availableQuantity(String sku);

    /**
     * Atomically reserves every quantity, or nothing.
     *
     * @throws InsufficientStockException    if any SKU lacks stock at reservation time (retryable after re-check)
     * @throws InventoryUnavailableException if the stock system cannot be reached
     */
    Reservation reserve(String orderId, Map<String, Integer> quantities);

    /** Returns reserved stock. Releasing an unknown or already-released reservation is a no-op. */
    void release(String reservationId);
}
