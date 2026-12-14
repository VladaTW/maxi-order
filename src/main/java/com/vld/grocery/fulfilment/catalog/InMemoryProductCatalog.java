package com.vld.grocery.fulfilment.catalog;

import com.vld.grocery.fulfilment.domain.Product;

import java.util.Collection;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.Optional;

/** Simple adapter for tests and local runs. */
public final class InMemoryProductCatalog implements ProductCatalog {

    private final Map<String, Product> products;

    public InMemoryProductCatalog(Collection<Product> products) {
        this.products = products.stream().collect(Collectors.toUnmodifiableMap(Product::sku, Function.identity()));
    }

    @Override
    public Optional<Product> findBySku(String sku) {
        return sku == null ? Optional.empty() : Optional.ofNullable(products.get(sku));
    }
}
