package com.vld.grocery.fulfilment.order;

import com.vld.grocery.fulfilment.domain.Order;
import com.vld.grocery.fulfilment.inventory.InMemoryInventory;
import com.vld.grocery.fulfilment.inventory.InsufficientStockException;
import com.vld.grocery.fulfilment.inventory.InventoryService;
import com.vld.grocery.fulfilment.inventory.InventoryUnavailableException;
import com.vld.grocery.fulfilment.inventory.Reservation;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/** Hand-written test doubles: small, explicit, and no mocking framework needed. */
final class TestDoubles {

    /** Captures published events so tests can assert on them. */
    static final class RecordingPublisher implements OrderEventPublisher {
        final List<Order> published = new ArrayList<>();

        @Override
        public void orderCreated(Order order) {
            published.add(order);
        }
    }

    /**
     * Wraps the real in-memory inventory and lets a test interfere with reservations,
     * e.g. simulate another customer buying stock between our availability check and our reservation.
     */
    static final class ScriptedInventory implements InventoryService {
        final InMemoryInventory delegate;
        final List<Consumer<InMemoryInventory>> beforeEachReserve = new ArrayList<>();
        int reserveCalls = 0;
        int releaseCalls = 0;
        boolean down = false;
        boolean rejectReservationsWithInsufficientStock = false;

        ScriptedInventory(InMemoryInventory delegate) {
            this.delegate = delegate;
        }

        /** Runs {@code action} just before the n-th reserve call (1-based) reaches the real inventory. */
        ScriptedInventory onReserveCall(int n, Consumer<InMemoryInventory> action) {
            while (beforeEachReserve.size() < n) {
                beforeEachReserve.add(inv -> { });
            }
            beforeEachReserve.set(n - 1, action);
            return this;
        }

        @Override
        public int availableQuantity(String sku) {
            if (down) {
                throw new InventoryUnavailableException("inventory service timed out");
            }
            return delegate.availableQuantity(sku);
        }

        @Override
        public Reservation reserve(String orderId, Map<String, Integer> quantities) {
            reserveCalls++;
            if (reserveCalls <= beforeEachReserve.size()) {
                beforeEachReserve.get(reserveCalls - 1).accept(delegate);
            }
            if (rejectReservationsWithInsufficientStock) {
                var first = quantities.entrySet().iterator().next();
                throw new InsufficientStockException(first.getKey(), first.getValue(), 0);
            }
            return delegate.reserve(orderId, quantities);
        }

        @Override
        public void release(String reservationId) {
            releaseCalls++;
            delegate.release(reservationId);
        }
    }

    /** A repository whose writes always fail, e.g. the database is down. */
    static final class BrokenRepository implements OrderRepository {
        @Override
        public Order save(Order order) {
            throw new IllegalStateException("database unavailable");
        }

        @Override
        public Optional<Order> findById(String orderId) {
            return Optional.empty();
        }

        @Override
        public Optional<Order> findByIdempotencyKey(String key) {
            return Optional.empty();
        }
    }

    private TestDoubles() {
    }
}
