package com.vld.grocery.fulfilment.domain;
import java.util.Objects;

/** A sellable catalogue item. */
public record Product(String sku, String name, Money unitPrice) {
    public Product {
        Objects.requireNonNull(sku, "sku");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(unitPrice, "unitPrice");
    }
}
