package com.vld.grocery.fulfilment.order;

import com.vld.grocery.fulfilment.domain.LineStatus;
import com.vld.grocery.fulfilment.domain.Money;
import com.vld.grocery.fulfilment.domain.Order;
import com.vld.grocery.fulfilment.domain.OrderLine;
import com.vld.grocery.fulfilment.domain.OrderStatus;
import com.vld.grocery.fulfilment.inventory.InMemoryInventory;
import com.vld.grocery.fulfilment.order.TestDoubles.BrokenRepository;
import com.vld.grocery.fulfilment.order.TestDoubles.RecordingPublisher;
import com.vld.grocery.fulfilment.order.TestDoubles.ScriptedInventory;
import com.vld.grocery.fulfilment.pricing.PricingService;
import com.vld.grocery.fulfilment.validation.OrderValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static com.vld.grocery.fulfilment.Fixtures.BANANAS;
import static com.vld.grocery.fulfilment.Fixtures.BREAD;
import static com.vld.grocery.fulfilment.Fixtures.CLOCK;
import static com.vld.grocery.fulfilment.Fixtures.COFFEE;
import static com.vld.grocery.fulfilment.Fixtures.MILK;
import static com.vld.grocery.fulfilment.Fixtures.WINE;
import static com.vld.grocery.fulfilment.Fixtures.catalog;
import static com.vld.grocery.fulfilment.Fixtures.deliveryPolicy;
import static com.vld.grocery.fulfilment.Fixtures.order;
import static com.vld.grocery.fulfilment.Fixtures.promotions;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderFulfilmentServiceTest {

    private ScriptedInventory inventory;
    private InMemoryOrderRepository repository;
    private RecordingPublisher publisher;
    private OrderFulfilmentService service;

    @BeforeEach
    void setUp() {
        Map<String, Integer> stock = new HashMap<>();
        stock.put(MILK.sku(), 20);
        stock.put(BREAD.sku(), 10);
        stock.put(BANANAS.sku(), 30);
        stock.put(COFFEE.sku(), 5);
        stock.put(WINE.sku(), 12);
        inventory = new ScriptedInventory(new InMemoryInventory(stock));
        repository = new InMemoryOrderRepository();
        publisher = new RecordingPublisher();
        service = serviceWith(repository);
    }

    private OrderFulfilmentService serviceWith(OrderRepository repo) {
        AtomicInteger ids = new AtomicInteger();
        return new OrderFulfilmentService(
                catalog(),
                inventory,
                new OrderValidator(catalog(), CLOCK),
                new PricingService(promotions(), deliveryPolicy()),
                repo,
                publisher,
                () -> "ORD-" + ids.incrementAndGet(),
                CLOCK,
                OrderFulfilmentService.DEFAULT_MAX_RESERVATION_ATTEMPTS);
    }

    private static OrderLine line(Order order, String sku) {
        return order.lines().stream().filter(l -> l.sku().equals(sku)).findFirst().orElseThrow();
    }

    // ---------------------------------------------------------------- happy path

    @Test
    @DisplayName("a valid, fully available order is priced, reserved, saved, published and CONFIRMED")
    void confirmsFullyAvailableOrder() {
        Order order = service.placeOrder(order().line(MILK, 2).line(COFFEE, 1).line(BANANAS, 3).build());

        assertEquals(OrderStatus.CONFIRMED, order.status());
        assertEquals("ORD-1", order.orderId());
        assertEquals("CUST-1", order.customerId());
        assertNotNull(order.reservationId());
        assertEquals(CLOCK.instant(), order.createdAt());
        assertTrue(order.issues().isEmpty());

        // milk 3.30 + coffee 4.50 + bananas 2.85 = 10.65 grossPrice; coffee -0.90, bananas -0.85
        assertEquals(Money.of("10.65"), order.subtotal());
        assertEquals(Money.of("1.75"), order.discountTotal());
        assertEquals(Money.of("4.50"), order.deliveryCharge());
        assertEquals(Money.of("13.40"), order.total());

        OrderLine coffee = line(order, COFFEE.sku());
        assertEquals(LineStatus.ALLOCATED, coffee.status());
        assertEquals("PROMO-COFFEE-20", coffee.appliedPromotionId());
        assertEquals(Money.of("3.60"), coffee.netPrice());

        assertEquals(18, inventory.availableQuantity(MILK.sku()));
        assertEquals(4, inventory.availableQuantity(COFFEE.sku()));
        assertEquals(27, inventory.availableQuantity(BANANAS.sku()));

        assertSame(order, repository.findById("ORD-1").orElseThrow());
        assertEquals(1, publisher.published.size());
        assertSame(order, publisher.published.get(0));
    }

    // ---------------------------------------------------------------- validation

    @Test
    @DisplayName("an invalid order is REJECTED_INVALID with reasons, and inventory is never touched")
    void rejectsInvalidOrderWithoutTouchingStock() {
        Order order = service.placeOrder(order().line(MILK, 0).line("NOPE", 1).build());

        assertEquals(OrderStatus.REJECTED_INVALID, order.status());
        assertEquals(2, order.issues().size());
        assertTrue(order.issues().stream().anyMatch(i -> i.startsWith("INVALID_QUANTITY")));
        assertTrue(order.issues().stream().anyMatch(i -> i.startsWith("UNKNOWN_PRODUCT")));
        assertEquals(Money.ZERO, order.total());
        assertNull(order.reservationId());

        assertEquals(0, inventory.reserveCalls);
        assertEquals(20, inventory.availableQuantity(MILK.sku()));
        assertTrue(repository.findById(order.orderId()).isPresent(), "rejected orders are kept for audit");
        assertEquals(1, publisher.published.size());
    }

    // ---------------------------------------------------------------- unavailable products

    @Test
    @DisplayName("shortages with partial fulfilment allowed: available items are reserved and the rest flagged")
    void partiallyConfirmsWhenCustomerAllowsIt() {
        inventory.delegate.reserve("SOMEONE-ELSE", Map.of(COFFEE.sku(), 5, BREAD.sku(), 8)); // coffee 0, bread 2 left

        Order order = service.placeOrder(order()
                .line(MILK, 2).line(BREAD, 3).line(COFFEE, 1).allowPartialFulfilment().build());

        assertEquals(OrderStatus.PARTIALLY_CONFIRMED, order.status());

        OrderLine milk = line(order, MILK.sku());
        assertEquals(LineStatus.ALLOCATED, milk.status());
        assertEquals(2, milk.allocatedQuantity());

        OrderLine bread = line(order, BREAD.sku());
        assertEquals(LineStatus.SHORT_ALLOCATED, bread.status());
        assertEquals(3, bread.requestedQuantity());
        assertEquals(2, bread.allocatedQuantity());
        assertEquals(Money.of("2.80"), bread.netPrice(), "customer pays only for what is allocated");

        OrderLine coffee = line(order, COFFEE.sku());
        assertEquals(LineStatus.UNAVAILABLE, coffee.status());
        assertEquals(0, coffee.allocatedQuantity());
        assertEquals(Money.ZERO, coffee.netPrice());

        assertEquals(Money.of("6.10"), order.subtotal()); // 3.30 + 2.80
        assertEquals(2, order.issues().size());
        assertEquals(0, inventory.availableQuantity(BREAD.sku()));
    }

    @Test
    @DisplayName("shortages without partial fulfilment: REJECTED_OUT_OF_STOCK and nothing is reserved")
    void rejectsShortOrderWhenPartialNotAllowed() {
        inventory.delegate.reserve("SOMEONE-ELSE", Map.of(COFFEE.sku(), 5));

        Order order = service.placeOrder(order().line(MILK, 2).line(COFFEE, 1).build());

        assertEquals(OrderStatus.REJECTED_OUT_OF_STOCK, order.status());
        assertEquals(LineStatus.UNAVAILABLE, line(order, COFFEE.sku()).status());
        assertEquals(Money.ZERO, order.total());
        assertNull(order.reservationId());
        assertEquals(0, inventory.reserveCalls);
        assertEquals(20, inventory.availableQuantity(MILK.sku()));
    }

    @Test
    @DisplayName("nothing available at all is REJECTED_OUT_OF_STOCK even if partial fulfilment is allowed")
    void rejectsWhenNothingAvailable() {
        inventory.delegate.reserve("SOMEONE-ELSE", Map.of(COFFEE.sku(), 5));

        Order order = service.placeOrder(order().line(COFFEE, 2).allowPartialFulfilment().build());

        assertEquals(OrderStatus.REJECTED_OUT_OF_STOCK, order.status());
        assertEquals(0, inventory.reserveCalls);
    }

    // ---------------------------------------------------------------- failed reservations

    @Test
    @DisplayName("stock taken by another order between check and reserve: re-checks and retries")
    void retriesAfterLosingARace() {
        // Just before our first reserve, someone else buys 8 bread, leaving 2 of the 3 we want.
        inventory.onReserveCall(1, inv -> inv.reserve("RIVAL", Map.of(BREAD.sku(), 8)));

        Order order = service.placeOrder(order().line(MILK, 1).line(BREAD, 3).allowPartialFulfilment().build());

        assertEquals(2, inventory.reserveCalls);
        assertEquals(OrderStatus.PARTIALLY_CONFIRMED, order.status());
        assertEquals(2, line(order, BREAD.sku()).allocatedQuantity());
        assertEquals(0, inventory.availableQuantity(BREAD.sku()));
        assertEquals(19, inventory.availableQuantity(MILK.sku()));
    }

    @Test
    @DisplayName("lost race leaves a shortage and partial is not allowed: REJECTED_OUT_OF_STOCK after re-check")
    void lostRaceThenShortWithoutPartial() {
        // We want all 10 bread; a rival takes 1 just before we reserve.
        inventory.onReserveCall(1, inv -> inv.reserve("RIVAL", Map.of(BREAD.sku(), 1)));

        Order order = service.placeOrder(order().line(BREAD, 10).build());

        assertEquals(1, inventory.reserveCalls, "the re-check finds the shortage, so no second reserve");
        assertEquals(OrderStatus.REJECTED_OUT_OF_STOCK, order.status());
        assertNull(order.reservationId());
        assertEquals(9, inventory.availableQuantity(BREAD.sku()), "we hold nothing");
    }

    @Test
    @DisplayName("inventory keeps refusing although availability looks fine: RESERVATION_FAILED after max attempts")
    void reservationFailedAfterMaxAttempts() {
        // e.g. availability is read from a lagging replica while the reservation hits the primary
        inventory.rejectReservationsWithInsufficientStock = true;

        Order order = service.placeOrder(order().line(COFFEE, 1).build());

        assertEquals(OrderFulfilmentService.DEFAULT_MAX_RESERVATION_ATTEMPTS, inventory.reserveCalls);
        assertEquals(OrderStatus.RESERVATION_FAILED, order.status());
        assertNull(order.reservationId());
        assertEquals(5, inventory.availableQuantity(COFFEE.sku()), "no stock is left held");
        assertFalse(order.issues().isEmpty());
        assertEquals(Money.ZERO, order.total());
        assertEquals(1, publisher.published.size());
    }

    @Test
    @DisplayName("inventory system down: RESERVATION_FAILED immediately, no retry storm")
    void inventoryOutageFailsFast() {
        inventory.down = true;

        Order order = service.placeOrder(order().line(MILK, 1).build());

        assertEquals(OrderStatus.RESERVATION_FAILED, order.status());
        assertEquals(0, inventory.reserveCalls);
        assertTrue(order.issues().get(0).contains("timed out"));
    }

    @Test
    @DisplayName("if saving the order fails after reserving, the reservation is released (compensation)")
    void releasesReservationWhenSaveFails() {
        service = serviceWith(new BrokenRepository());

        assertThrows(IllegalStateException.class, () -> service.placeOrder(order().line(MILK, 5).build()));

        assertEquals(1, inventory.releaseCalls);
        assertEquals(20, inventory.availableQuantity(MILK.sku()));
        assertTrue(publisher.published.isEmpty(), "nothing is announced for an order that was not stored");
    }

    // ---------------------------------------------------------------- idempotency

    @Test
    @DisplayName("resubmitting with the same idempotency key returns the original order and reserves once")
    void idempotentResubmission() {
        var request = order().idempotencyKey("checkout-abc").line(MILK, 2).build();

        Order first = service.placeOrder(request);
        Order second = service.placeOrder(request);

        assertSame(first, second);
        assertEquals(1, inventory.reserveCalls);
        assertEquals(18, inventory.availableQuantity(MILK.sku()));
        assertEquals(1, publisher.published.size());
    }
}
