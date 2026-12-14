package com.vld.grocery.fulfilment;

import com.vld.grocery.fulfilment.catalog.InMemoryProductCatalog;
import com.vld.grocery.fulfilment.domain.DeliveryDetails;
import com.vld.grocery.fulfilment.domain.Money;
import com.vld.grocery.fulfilment.domain.OrderLineRequest;
import com.vld.grocery.fulfilment.domain.OrderRequest;
import com.vld.grocery.fulfilment.domain.Product;
import com.vld.grocery.fulfilment.pricing.DeliveryChargePolicy;
import com.vld.grocery.fulfilment.pricing.MultiBuyPromotion;
import com.vld.grocery.fulfilment.pricing.PercentageOffPromotion;
import com.vld.grocery.fulfilment.pricing.Promotion;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** Shared test data: a small grocery catalogue, promotions and a fixed clock. */
public final class Fixtures {

    public static final ZoneId LONDON = ZoneId.of("Europe/London");
    /** "Now" for every test: Monday 7 Dec 2026, 10:00 in London. */
    public static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-07T10:00:00Z"), LONDON);
    public static final LocalDateTime TOMORROW_9AM = LocalDateTime.of(2026, 12, 8, 9, 0);

    public static final Product MILK = new Product("MILK-2L", "Semi-skimmed milk 2L", Money.of("1.65"));
    public static final Product BREAD = new Product("BREAD-WH", "White bread 800g", Money.of("1.40"));
    public static final Product BANANAS = new Product("BANANA-5", "Bananas x5", Money.of("0.95"));
    public static final Product COFFEE = new Product("COFFEE-227", "Ground coffee 227g", Money.of("4.50"));
    public static final Product WINE = new Product("WINE-RED", "Red wine 75cl", Money.of("8.00"));

    public static InMemoryProductCatalog catalog() {
        return new InMemoryProductCatalog(List.of(MILK, BREAD, BANANAS, COFFEE, WINE));
    }

    /** 20% off coffee; bananas 3 for £2.00. */
    public static List<Promotion> promotions() {
        return List.of(
                new PercentageOffPromotion("PROMO-COFFEE-20", COFFEE.sku(), 20),
                new MultiBuyPromotion("PROMO-BANANA-3FOR2", BANANAS.sku(), 3, Money.of("2.00")));
    }

    /** £4.50 delivery, free when goods (after discounts) reach £40. */
    public static DeliveryChargePolicy deliveryPolicy() {
        return new DeliveryChargePolicy(Money.of("4.50"), Money.of("40.00"));
    }

    public static DeliveryDetails validDelivery() {
        return new DeliveryDetails("Alex Smith", "10 Downing Street", "SW1A 2AA", TOMORROW_9AM);
    }

    public static RequestBuilder order() {
        return new RequestBuilder();
    }

    /** Fluent builder so each test states only what matters to it. */
    public static final class RequestBuilder {
        private String idempotencyKey = null;
        private String customerId = "CUST-1";
        private final List<OrderLineRequest> lines = new ArrayList<>();
        private DeliveryDetails delivery = validDelivery();
        private boolean allowPartial = false;

        public RequestBuilder line(Product product, int quantity) {
            return line(product.sku(), quantity);
        }

        public RequestBuilder line(String sku, int quantity) {
            lines.add(new OrderLineRequest(sku, quantity));
            return this;
        }

        public RequestBuilder customer(String customerId) {
            this.customerId = customerId;
            return this;
        }

        public RequestBuilder delivery(DeliveryDetails delivery) {
            this.delivery = delivery;
            return this;
        }

        public RequestBuilder allowPartialFulfilment() {
            this.allowPartial = true;
            return this;
        }

        public RequestBuilder idempotencyKey(String key) {
            this.idempotencyKey = key;
            return this;
        }

        public OrderRequest build() {
            return new OrderRequest(idempotencyKey, customerId, List.copyOf(lines), delivery, allowPartial);
        }
    }

    private Fixtures() {
    }
}
