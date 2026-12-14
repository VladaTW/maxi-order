# Order Fulfilment Service

Places an online grocery order. Given products, quantities and delivery details, it:

1. validates the order,
2. checks product availability,
3. calculates prices and promotions,
4. reserves stock,
5. creates an order with an appropriate status,
6. handles unavailable products and failed reservations.

Java 21, no framework in the core, JUnit 5 tests. Built test-first. The git history has a **red** commit (tests only) followed by a **green** commit (implementation).

Built with Gradle (Kotlin DSL) through the wrapper, so no local Gradle install is needed:

```bash
./gradlew test        # gradlew.bat test on Windows
./gradlew build       # compile, test and package the jar
```

---

## Design

Hexagonal ("ports and adapters"): the domain and the use case know nothing about HTTP, databases or Kafka. They depend on small interfaces (ports), and the infrastructure plugs in behind them. That is what makes the core fast to test-drive, and it is also where Spring Boot and Kafka attach later.

```
com.example.grocery.fulfilment
├── domain       Money, Product, OrderRequest, Order, OrderLine, OrderStatus, LineStatus, DeliveryDetails
├── validation   OrderValidator, ValidationError, ValidationCode
├── pricing      PricingService, Promotion (PercentageOff, MultiBuy), DeliveryChargePolicy
├── inventory    InventoryService (port), InMemoryInventory, Reservation, exceptions
├── catalog      ProductCatalog (port), InMemoryProductCatalog
└── order        OrderFulfilmentService (use case), OrderRepository (port), OrderEventPublisher (port)
```

### Flow of `placeOrder`

```mermaid
flowchart TD
    A[OrderRequest] --> B{Idempotency key seen before?}
    B -- yes --> Z[Return existing order]
    B -- no --> C{Valid?}
    C -- no --> R1[REJECTED_INVALID]
    C -- yes --> D[Check availability per line]
    D -- inventory down --> R4[RESERVATION_FAILED]
    D --> E{Nothing available, or shortage and partial not allowed?}
    E -- yes --> R2[REJECTED_OUT_OF_STOCK]
    E -- no --> F[Reserve allocated quantities atomically]
    F -- lost race, attempts left --> D
    F -- lost race, out of attempts --> R4
    F -- inventory down --> R4
    F -- ok --> G[Price allocated lines + promotions + delivery]
    G --> H[Save order]
    H -- fails --> X[Release reservation, rethrow]
    H -- ok --> I[Publish event]
    I --> J[CONFIRMED / PARTIALLY_CONFIRMED]
```

Every business outcome is an `Order` with a status, and every outcome is saved and published, rejections included. That gives an audit trail and lets downstream systems such as customer notifications react. Only infrastructure failures while saving are thrown.

### Statuses

| Order status | When | Stock held? | Charged |
|---|---|---|---|
| `CONFIRMED` | every line reserved in full | yes | priced total |
| `PARTIALLY_CONFIRMED` | customer allowed partial fulfilment; some lines short or unavailable | yes, for what's allocated | only what's allocated |
| `REJECTED_INVALID` | failed validation | no, inventory never called | £0 |
| `REJECTED_OUT_OF_STOCK` | nothing available, or a shortage when partial isn't allowed | no | £0 |
| `RESERVATION_FAILED` | kept losing the reservation race, or the inventory system is down | no | £0 |

Line statuses: `ALLOCATED`, `SHORT_ALLOCATED` (e.g. wanted 3, got 2) and `UNAVAILABLE`.

### Key decisions

- **Partial fulfilment is the customer's choice** (`allowPartialFulfilment`). This mirrors how UK grocers let you opt in or out of substitutions and shortages. The customer is charged only for what was allocated.
- **Availability check ≠ reservation.** `availableQuantity` may be stale because it may come from a cache or replica (see Kafka below), so `reserve` is atomic and authoritative. If stock moved in between (`InsufficientStockException`), the service re-checks availability and retries, up to 3 attempts by default. The re-check may now show a shortage, which then follows the partial-fulfilment rules.
- **Outages fail fast.** `InventoryUnavailableException` gives `RESERVATION_FAILED` straight away, with no in-line retry storm. Retrying with backoff belongs to the transport (a Kafka retry topic or Resilience4j).
- **Compensation.** If saving the order fails after stock was reserved, the reservation is released, so stock is never held for an order that doesn't exist. `release` is idempotent.
- **Idempotency.** A client-supplied key (e.g. the checkout ID) makes resubmission safe. That is essential once requests arrive by Kafka with at-least-once delivery.
- **Pricing.** Each line gets one promotion, the best for the customer, with no stacking. A discount is capped at the line value. Delivery is £4.50 below £40 of *discounted* goods and free at or above it. Money is `BigDecimal` at 2dp, rounded half-up.
- **Validation collects all errors** rather than stopping at the first. It covers the customer, lines (1–100, quantity 1–99, no duplicates, known SKU) and delivery (recipient, address, UK postcode, slot at least 2h ahead and no more than 14 days out).

### Tests (45)

| Test class | Covers |
|---|---|
| `MoneyTest` | scale, arithmetic, rounding, no negatives |
| `OrderValidatorTest` | every validation rule, collecting all errors |
| `PricingServiceTest` | percentage off, multi-buy with remainder, best-promotion selection, cap, delivery threshold on discounted goods |
| `InMemoryInventoryTest` | all-or-nothing reservation, idempotent release, no overselling under 50 concurrent threads |
| `OrderFulfilmentServiceTest` | happy path, invalid, partial vs. reject on shortage, nothing available, lost race then retry, lost race then shortage, persistent reservation failure, outage, compensation on save failure, idempotent resubmission |

The tests use hand-written test doubles (`TestDoubles`) rather than a mocking library. `ScriptedInventory` wraps the real in-memory inventory and can inject a rival purchase just before a reservation, so race conditions are tested deterministically.

---

## Weaving in Spring Boot

The core stays framework-free. Spring Boot becomes the **outer layer**, made up of wiring, adapters and operations.

### 1. Wiring: the service as a bean

```java
@Configuration
@EnableConfigurationProperties(FulfilmentProperties.class)
class FulfilmentConfig {

    @Bean Clock clock() { return Clock.system(ZoneId.of("Europe/London")); }

    @Bean OrderValidator orderValidator(ProductCatalog catalog, Clock clock) {
        return new OrderValidator(catalog, clock);
    }

    @Bean PricingService pricingService(PromotionRepository promotions, FulfilmentProperties p) {
        return new PricingService(promotions.activePromotions(),
                new DeliveryChargePolicy(p.deliveryCharge(), p.freeDeliveryThreshold()));
    }

    @Bean OrderFulfilmentService orderFulfilmentService(ProductCatalog catalog, InventoryService inventory,
            OrderValidator validator, PricingService pricing, OrderRepository repo,
            OrderEventPublisher events, Clock clock, FulfilmentProperties p) {
        return new OrderFulfilmentService(catalog, inventory, validator, pricing, repo, events,
                () -> UUID.randomUUID().toString(), clock, p.maxReservationAttempts());
    }
}

@ConfigurationProperties("fulfilment")   // application.yml: fulfilment.delivery-charge: 4.50 ...
record FulfilmentProperties(Money deliveryCharge, Money freeDeliveryThreshold, int maxReservationAttempts) {}
```

Keeping the `@Bean` method rather than annotating the domain class with `@Service` keeps the core portable and the unit tests Spring-free.

### 2. REST adapter

```java
@RestController
@RequestMapping("/orders")
class OrderController {
    private final OrderFulfilmentService service;

    @PostMapping
    ResponseEntity<OrderResponse> place(@RequestHeader("Idempotency-Key") String key,
                                        @RequestBody PlaceOrderDto body) {
        Order order = service.placeOrder(body.toRequest(key));
        HttpStatus http = switch (order.status()) {
            case CONFIRMED, PARTIALLY_CONFIRMED -> HttpStatus.CREATED;      // 201
            case REJECTED_INVALID             -> HttpStatus.UNPROCESSABLE_ENTITY; // 422
            case REJECTED_OUT_OF_STOCK        -> HttpStatus.CONFLICT;     // 409
            case RESERVATION_FAILED           -> HttpStatus.SERVICE_UNAVAILABLE;  // 503 + Retry-After
        };
        return ResponseEntity.status(http).body(OrderResponse.from(order));
    }
}
```

### 3. Other adapters and operations

| Concern | Spring piece |
|---|---|
| `OrderRepository` | Spring Data JPA/JDBC adapter. A **unique index on `idempotency_key`** closes the race of two identical requests arriving simultaneously. Make `placeOrder` `@Transactional` in a thin application-service wrapper. |
| `InventoryService` | `RestClient`/`WebClient` adapter to the inventory/WMS API. Use **Resilience4j** `@TimeLimiter` + `@CircuitBreaker`, mapping timeouts and open circuits to `InventoryUnavailableException`. |
| `ProductCatalog` | adapter over the product/pricing API with `@Cacheable` (Caffeine), evicted by Kafka price-change events. |
| Observability | Actuator health groups (DB, Kafka, inventory). Micrometer counter `orders.placed{status=...}` and a timer on `placeOrder`. Tracing propagates the trace ID into Kafka headers. |
| Testing | Keep the 45 fast unit tests. Add `@WebMvcTest` for the controller, `@DataJpaTest` for the repository, and `@SpringBootTest` + **Testcontainers** (Postgres, Kafka) for a few end-to-end paths. |

---

## Weaving in Kafka

Kafka fits in four places: as an **input** (order commands), as an **output** (order events), as a **feed of reference data** (stock levels, prices, promotions), and as the backbone of the **saga** that follows order creation.

```
 checkout ──► orders.submitted ──► [Order Fulfilment] ──► outbox ──► orders.events ──► picking / payments / notifications
                                       ▲      ▲
 WMS ──► inventory.stock-levels ───────┘      │      (compacted; local availability cache)
 pricing ──► catalog.prices / promotions ─────┘      (compacted; refresh catalogue and promotions)
 payments ──► payments.events ──► [Order Fulfilment] ──► release reservation on payment failure (saga compensation)
```

### 1. Inbound commands: `orders.submitted`

Checkout publishes a `SubmitOrder` command, and this service consumes it:

```java
@KafkaListener(topics = "orders.submitted", groupId = "order-fulfilment")
void onSubmit(ConsumerRecord<String, SubmitOrderCommand> record) {
    // checkoutId is the idempotency key, so redelivery (at-least-once) returns the same order
    service.placeOrder(record.value().toRequest(record.value().checkoutId()));
}
```

- **Key by `customerId`.** That keeps one customer's submissions ordered on a single partition, and the key also spreads load across partitions.
- **Idempotency key = checkout ID.** At-least-once delivery plus an idempotent handler gives effectively-once processing, without needing Kafka transactions on the consumer side.
- **Error handling:** use `DefaultErrorHandler` with exponential backoff for transient errors, and a dead-letter topic `orders.submitted.DLT` for poison messages (bad JSON, schema mismatch). Business rejections are *not* errors: they produce a `REJECTED_*` order and event, never a DLT entry.
- `RESERVATION_FAILED` orders caused by an outage can be re-driven automatically through a delayed retry topic (`@RetryableTopic`), or the customer can be told to try again.

### 2. Outbound events: `orders.events`, via a transactional outbox

The `OrderEventPublisher` port becomes an **outbox adapter**. It inserts the event into an `outbox` table *in the same DB transaction* as the order. Debezium (CDC) or a small scheduled relay then publishes that table to Kafka. This removes the dual-write problem: today, if the process died between `save` and `publish`, the order would exist but never be announced.

```java
@Component
class OutboxOrderEventPublisher implements OrderEventPublisher {
    private final OutboxRepository outbox;
    @Override public void orderCreated(Order order) {
        outbox.save(OutboxEvent.of("Order", order.orderId(), eventTypeFor(order.status()), toJson(order)));
    }
}
```

- Event types: `OrderConfirmed`, `OrderPartiallyConfirmed`, `OrderRejected`, `OrderReservationFailed`, keyed by `orderId`.
- Use Avro or Protobuf with a **Schema Registry** so consumers (picking, payments, CRM, analytics) can evolve independently.
- Consumers: **picking/WMS** schedules the pick for the delivery slot; **payments** authorises the total; **notifications** emails "your order is confirmed, but 1 item is unavailable".

### 3. Reference data as compacted topics

- **`inventory.stock-levels`** (compacted, keyed by SKU) is fed by the WMS. A Kafka Streams `KTable`, or a simple consumer into Caffeine/Redis, gives a **local, fast `availableQuantity`**. It is slightly stale by design, which is exactly why the core treats `reserve` as authoritative and re-checks on `InsufficientStockException`. That behaviour is already covered by tests.
- **`catalog.prices` / `promotions`** (compacted) refresh `ProductCatalog` and the promotion list without restarts.

### 4. Saga after creation

A reservation is only the first step. The order then goes through payment, picking and delivery as a **choreographed saga** over Kafka:

- `PaymentFailed` (on `payments.events`) → this service releases the reservation (`InventoryService.release` is idempotent, so redelivery is safe) and emits `OrderCancelled`.
- Reservations should carry a **TTL** on the inventory side as a backstop: if every compensation fails, stock frees itself.

### Kafka configuration checklist

- Producer: `acks=all`, `enable.idempotence=true`.
- Consumer: manual acknowledgement after `placeOrder` returns; `isolation.level=read_committed` when consuming topics written transactionally.
- Topics: replication factor 3, `min.insync.replicas=2`; compaction for reference-data topics.
- Partitions sized for peak (e.g. the Christmas slot rush), with consumer concurrency ≤ partitions.

---

## What's deliberately left out

- Real adapters (JPA, HTTP inventory client, Kafka) are sketched above, not implemented. The in-memory adapters stand in for them.
- Substitutions (offer an alternative product for an unavailable one) would be a natural next policy. It would slot in after allocation, before reservation.
- Order-level promotions (e.g. £5 off £60) would be a second `Promotion`-style interface applied in `PricingService` after line pricing.
