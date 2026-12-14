package com.vld.grocery.fulfilment.domain;

/** One line of what the customer asked for. Deliberately unvalidated: see {@code OrderValidator}. */
public record OrderLineRequest(String sku, int quantity) {
}
