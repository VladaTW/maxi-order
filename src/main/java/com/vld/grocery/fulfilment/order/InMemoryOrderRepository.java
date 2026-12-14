package com.vld.grocery.fulfilment.order;


import com.vld.grocery.fulfilment.domain.Order;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Simple adapter for tests and local runs. */
public final class InMemoryOrderRepository implements OrderRepository {

    private final Map<String, Order> byId = new ConcurrentHashMap<>();
    private final Map<String, Order> byIdempotencyKey = new ConcurrentHashMap<>();

    @Override
    public Order save(Order order) {
        byId.put(order.orderId(), order);
        if (order.idempotencyKey() != null) {
            byIdempotencyKey.put(order.idempotencyKey(), order);
        }
        return order;
    }

    @Override
    public Optional<Order> findById(String orderId) {
        return Optional.ofNullable(byId.get(orderId));
    }

    @Override
    public Optional<Order> findByIdempotencyKey(String idempotencyKey) {
        return Optional.ofNullable(byIdempotencyKey.get(idempotencyKey));
    }
}
