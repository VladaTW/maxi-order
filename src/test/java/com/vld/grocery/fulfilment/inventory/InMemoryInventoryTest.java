package com.vld.grocery.fulfilment.inventory;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryInventoryTest {

    private final InMemoryInventory inventory = new InMemoryInventory(Map.of("MILK-2L", 10, "BREAD-WH", 2));

    @Test
    void reportsAvailableQuantity() {
        assertEquals(10, inventory.availableQuantity("MILK-2L"));
        assertEquals(0, inventory.availableQuantity("NOT-STOCKED"));
    }

    @Test
    void reservingReducesAvailability() {
        Reservation reservation = inventory.reserve("ORD-1", Map.of("MILK-2L", 3, "BREAD-WH", 2));

        assertEquals("ORD-1", reservation.orderId());
        assertEquals(Map.of("MILK-2L", 3, "BREAD-WH", 2), reservation.quantities());
        assertEquals(7, inventory.availableQuantity("MILK-2L"));
        assertEquals(0, inventory.availableQuantity("BREAD-WH"));
    }

    @Test
    @DisplayName("reservation is all-or-nothing: one short line reserves nothing")
    void reservationIsAtomic() {
        InsufficientStockException ex = assertThrows(InsufficientStockException.class,
                () -> inventory.reserve("ORD-1", Map.of("MILK-2L", 3, "BREAD-WH", 5)));

        assertEquals("BREAD-WH", ex.sku());
        assertEquals(5, ex.requested());
        assertEquals(2, ex.available());
        assertEquals(10, inventory.availableQuantity("MILK-2L"));
        assertEquals(2, inventory.availableQuantity("BREAD-WH"));
    }

    @Test
    void releasingReturnsStock() {
        Reservation reservation = inventory.reserve("ORD-1", Map.of("MILK-2L", 4));
        inventory.release(reservation.reservationId());
        assertEquals(10, inventory.availableQuantity("MILK-2L"));
    }

    @Test
    @DisplayName("release is idempotent, so a retried compensation cannot create phantom stock")
    void releaseIsIdempotent() {
        Reservation reservation = inventory.reserve("ORD-1", Map.of("MILK-2L", 4));
        inventory.release(reservation.reservationId());
        inventory.release(reservation.reservationId());
        inventory.release("UNKNOWN");
        assertEquals(10, inventory.availableQuantity("MILK-2L"));
    }

    @Test
    @DisplayName("concurrent orders never oversell")
    void neverOversellsUnderContention() throws Exception {
        int threads = 50;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();

        for (int i = 0; i < threads; i++) {
            String orderId = "ORD-" + i;
            pool.submit(() -> {
                start.await();
                try {
                    inventory.reserve(orderId, Map.of("MILK-2L", 1));
                    succeeded.incrementAndGet();
                } catch (InsufficientStockException e) {
                    rejected.incrementAndGet();
                }
                return null;
            });
        }
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));

        assertEquals(10, succeeded.get());
        assertEquals(40, rejected.get());
        assertEquals(0, inventory.availableQuantity("MILK-2L"));
    }
}
