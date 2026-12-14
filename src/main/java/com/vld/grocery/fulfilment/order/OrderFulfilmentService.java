package com.vld.grocery.fulfilment.order;


import com.vld.grocery.fulfilment.catalog.ProductCatalog;
import com.vld.grocery.fulfilment.domain.LineStatus;
import com.vld.grocery.fulfilment.domain.Money;
import com.vld.grocery.fulfilment.domain.Order;
import com.vld.grocery.fulfilment.domain.OrderLine;
import com.vld.grocery.fulfilment.domain.OrderLineRequest;
import com.vld.grocery.fulfilment.domain.OrderRequest;
import com.vld.grocery.fulfilment.domain.OrderStatus;
import com.vld.grocery.fulfilment.domain.Product;
import com.vld.grocery.fulfilment.inventory.InsufficientStockException;
import com.vld.grocery.fulfilment.inventory.InventoryService;
import com.vld.grocery.fulfilment.inventory.InventoryUnavailableException;
import com.vld.grocery.fulfilment.inventory.Reservation;
import com.vld.grocery.fulfilment.pricing.LineToPrice;
import com.vld.grocery.fulfilment.pricing.PricedLine;
import com.vld.grocery.fulfilment.pricing.PricedOrder;
import com.vld.grocery.fulfilment.pricing.PricingService;
import com.vld.grocery.fulfilment.validation.OrderValidator;
import com.vld.grocery.fulfilment.validation.ValidationError;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Places a grocery order:
 * <ol>
 *   <li>returns the existing order for a repeated idempotency key;</li>
 *   <li>validates the request;</li>
 *   <li>checks availability line by line and applies the customer's partial-fulfilment choice;</li>
 *   <li>reserves the allocatable quantities atomically, re-checking and retrying if stock moved underneath us;</li>
 *   <li>prices only what will be delivered, applying promotions and delivery charge;</li>
 *   <li>saves the order with its status (releasing the reservation if saving fails) and publishes it.</li>
 * </ol>
 * Every outcome is an {@link Order} with a status; only infrastructure failures while saving are thrown.
 * Framework-free: Spring Boot and Kafka wire in through the constructor's ports (see README).
 */
public final class OrderFulfilmentService {

    public static final int DEFAULT_MAX_RESERVATION_ATTEMPTS = 3;

    private final ProductCatalog catalog;
    private final InventoryService inventory;
    private final OrderValidator validator;
    private final PricingService pricing;
    private final OrderRepository repository;
    private final OrderEventPublisher events;
    private final Supplier<String> orderIds;
    private final Clock clock;
    private final int maxReservationAttempts;

    public OrderFulfilmentService(ProductCatalog catalog,
                                  InventoryService inventory,
                                  OrderValidator validator,
                                  PricingService pricing,
                                  OrderRepository repository,
                                  OrderEventPublisher events,
                                  Supplier<String> orderIds,
                                  Clock clock,
                                  int maxReservationAttempts) {
        if (maxReservationAttempts < 1) {
            throw new IllegalArgumentException("maxReservationAttempts must be at least 1");
        }
        this.catalog = catalog;
        this.inventory = inventory;
        this.validator = validator;
        this.pricing = pricing;
        this.repository = repository;
        this.events = events;
        this.orderIds = orderIds;
        this.clock = clock;
        this.maxReservationAttempts = maxReservationAttempts;
    }

    public Order placeOrder(OrderRequest request) {
        if (request.idempotencyKey() != null) {
            Optional<Order> existing = repository.findByIdempotencyKey(request.idempotencyKey());
            if (existing.isPresent()) {
                return existing.get();
            }
        }

        String orderId = orderIds.get();

        List<ValidationError> errors = validator.validate(request);
        if (!errors.isEmpty()) {
            List<String> issues = errors.stream().map(ValidationError::toString).toList();
            return saveAndPublish(unaccepted(orderId, request, OrderStatus.REJECTED_INVALID, List.of(), issues));
        }

        Map<String, Product> products = lookUpProducts(request);

        for (int attempt = 1; ; attempt++) {
            Allocation allocation;
            try {
                allocation = allocate(request, products);
            } catch (InventoryUnavailableException e) {
                return saveAndPublish(reservationFailed(orderId, request, "Inventory unavailable: " + e.getMessage()));
            }

            if (allocation.nothingAvailable() || (allocation.hasShortages() && !request.allowPartialFulfilment())) {
                return saveAndPublish(unaccepted(orderId, request, OrderStatus.REJECTED_OUT_OF_STOCK,
                    allocation.unpricedLines(), allocation.shortageIssues()));
            }

            Reservation reservation;
            try {
                reservation = inventory.reserve(orderId, allocation.quantitiesToReserve());
            } catch (InsufficientStockException e) {
                if (attempt < maxReservationAttempts) {
                    continue; // stock moved since we looked: re-check availability and try again
                }
                return saveAndPublish(reservationFailed(orderId, request,
                    "Could not reserve stock after " + attempt + " attempts: " + e.getMessage()));
            } catch (InventoryUnavailableException e) {
                return saveAndPublish(reservationFailed(orderId, request, "Inventory unavailable: " + e.getMessage()));
            }

            Order order = accepted(orderId, request, allocation, reservation);
            saveOrReleaseReservation(order, reservation);
            events.orderCreated(order);
            return order;
        }
    }

    // ------------------------------------------------------------------ allocation

    private Map<String, Product> lookUpProducts(OrderRequest request) {
        Map<String, Product> products = new HashMap<>();
        for (OrderLineRequest line : request.lines()) {
            // validation guarantees every SKU exists
            products.put(line.sku(), catalog.findBySku(line.sku()).orElseThrow());
        }
        return products;
    }

    private Allocation allocate(OrderRequest request, Map<String, Product> products) {
        List<AllocatedLine> lines = new ArrayList<>();
        for (OrderLineRequest line : request.lines()) {
            int available = Math.max(0, inventory.availableQuantity(line.sku()));
            lines.add(new AllocatedLine(products.get(line.sku()), line.quantity(), Math.min(line.quantity(), available)));
        }
        return new Allocation(lines);
    }

    private record AllocatedLine(Product product, int requested, int allocated) {

        LineStatus status() {
            if (allocated == requested) {
                return LineStatus.ALLOCATED;
            }
            return allocated == 0 ? LineStatus.UNAVAILABLE : LineStatus.SHORT_ALLOCATED;
        }

        OrderLine unpriced() {
            return new OrderLine(product.sku(), product.name(), requested, 0, status(),
                product.unitPrice(), Money.ZERO, Money.ZERO, Money.ZERO, null);
        }

        OrderLine priced(PricedLine p) {
            return new OrderLine(product.sku(), product.name(), requested, allocated, status(),
                product.unitPrice(), p.grossPrice(), p.discount(), p.netPrice(), p.appliedPromotionId());
        }
    }

    private record Allocation(List<AllocatedLine> lines) {

        boolean nothingAvailable() {
            return lines.stream().allMatch(l -> l.allocated() == 0);
        }

        boolean hasShortages() {
            return lines.stream().anyMatch(l -> l.status() != LineStatus.ALLOCATED);
        }

        Map<String, Integer> quantitiesToReserve() {
            Map<String, Integer> quantities = new LinkedHashMap<>();
            lines.stream().filter(l -> l.allocated() > 0).forEach(l -> quantities.put(l.product().sku(), l.allocated()));
            return quantities;
        }

        List<OrderLine> unpricedLines() {
            return lines.stream().map(AllocatedLine::unpriced).toList();
        }

        List<String> shortageIssues() {
            return lines.stream()
                .filter(l -> l.status() != LineStatus.ALLOCATED)
                .map(l -> l.status() == LineStatus.UNAVAILABLE
                    ? l.product().sku() + ": unavailable"
                    : l.product().sku() + ": requested " + l.requested() + ", only " + l.allocated() + " available")
                .toList();
        }
    }

    // ------------------------------------------------------------------ building orders

    private Order accepted(String orderId, OrderRequest request, Allocation allocation, Reservation reservation) {
        List<AllocatedLine> toPrice = allocation.lines().stream().filter(l -> l.allocated() > 0).toList();
        PricedOrder priced = pricing.price(toPrice.stream().map(l -> new LineToPrice(l.product(), l.allocated())).toList());

        Map<String, PricedLine> pricedBySku = new HashMap<>();
        priced.lines().forEach(p -> pricedBySku.put(p.product().sku(), p));

        List<OrderLine> lines = allocation.lines().stream()
            .map(l -> l.allocated() > 0 ? l.priced(pricedBySku.get(l.product().sku())) : l.unpriced())
            .toList();

        OrderStatus status = allocation.hasShortages() ? OrderStatus.PARTIALLY_CONFIRMED : OrderStatus.CONFIRMED;
        return new Order(orderId, request.idempotencyKey(), request.customerId(), status, lines, request.delivery(),
            priced.subtotal(), priced.discountTotal(), priced.deliveryCharge(), priced.total(),
            reservation.reservationId(), allocation.shortageIssues(), clock.instant());
    }

    private Order unaccepted(String orderId, OrderRequest request, OrderStatus status, List<OrderLine> lines, List<String> issues) {
        return new Order(orderId, request.idempotencyKey(), request.customerId(), status, lines, request.delivery(),
            Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO, null, issues, clock.instant());
    }

    private Order reservationFailed(String orderId, OrderRequest request, String reason) {
        return unaccepted(orderId, request, OrderStatus.RESERVATION_FAILED, List.of(), List.of(reason));
    }

    // ------------------------------------------------------------------ persistence

    private Order saveAndPublish(Order order) {
        repository.save(order);
        events.orderCreated(order);
        return order;
    }

    /** Compensation: never leave stock held for an order that does not exist. */
    private void saveOrReleaseReservation(Order order, Reservation reservation) {
        try {
            repository.save(order);
        } catch (RuntimeException saveFailure) {
            try {
                inventory.release(reservation.reservationId());
            } catch (RuntimeException releaseFailure) {
                // Stock stays held until the reservation's TTL expires on the inventory side.
                saveFailure.addSuppressed(releaseFailure);
            }
            throw saveFailure;
        }
    }
}
