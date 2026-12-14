package com.vld.grocery.fulfilment.order;

import com.vld.grocery.fulfilment.domain.Order;

import java.util.Optional;

public interface OrderRepository {
    Order save(Order order);

    Optional<Order> findById(String orderId);

    Optional<Order> findByIdempotencyKey(String idempotencyKey);
}
