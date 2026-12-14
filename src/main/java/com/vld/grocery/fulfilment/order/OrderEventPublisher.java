package com.vld.grocery.fulfilment.order;

import com.vld.grocery.fulfilment.domain.Order;

/**
 * Port: tells the rest of the business an order exists (picking, payments, customer notifications).
 * The Kafka adapter lives outside the domain; see README.
 */
public interface OrderEventPublisher {

    void orderCreated(Order order);
}
