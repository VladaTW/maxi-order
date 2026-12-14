package com.vld.grocery.fulfilment.catalog;
import com.vld.grocery.fulfilment.domain.Product;
import java.util.Optional;

/** Port: where product details and current prices come from (PIM, pricing service, DB...). */
public interface ProductCatalog {
    Optional<Product> findBySku(String sku);

}





