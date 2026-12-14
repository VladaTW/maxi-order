package com.vld.grocery.fulfilment.pricing;

import com.vld.grocery.fulfilment.domain.Product;

/** A product and the quantity actually being sold (i.e. after allocation). */
public record LineToPrice(Product product, int quantity) {
}
