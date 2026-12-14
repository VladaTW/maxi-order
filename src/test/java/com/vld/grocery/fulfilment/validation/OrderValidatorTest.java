package com.vld.grocery.fulfilment.validation;

import com.vld.grocery.fulfilment.domain.DeliveryDetails;
import com.vld.grocery.fulfilment.domain.OrderRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static com.vld.grocery.fulfilment.Fixtures.BREAD;
import static com.vld.grocery.fulfilment.Fixtures.CLOCK;
import static com.vld.grocery.fulfilment.Fixtures.MILK;
import static com.vld.grocery.fulfilment.Fixtures.TOMORROW_9AM;
import static com.vld.grocery.fulfilment.Fixtures.catalog;
import static com.vld.grocery.fulfilment.Fixtures.order;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderValidatorTest {

    private final OrderValidator validator = new OrderValidator(catalog(), CLOCK);

    private Set<ValidationCode> codes(OrderRequest request) {
        return validator.validate(request).stream().map(ValidationError::code).collect(Collectors.toSet());
    }

    private DeliveryDetails deliveryWith(String name, String address, String postcode, LocalDateTime slot) {
        return new DeliveryDetails(name, address, postcode, slot);
    }

    @Test
    void acceptsAWellFormedOrder() {
        List<ValidationError> errors = validator.validate(order().line(MILK, 2).line(BREAD, 1).build());
        assertTrue(errors.isEmpty(), "expected no errors but got " + errors);
    }

    @Test
    void requiresACustomer() {
        assertEquals(Set.of(ValidationCode.MISSING_CUSTOMER), codes(order().customer(" ").line(MILK, 1).build()));
    }

    @Test
    void requiresAtLeastOneLine() {
        assertEquals(Set.of(ValidationCode.NO_LINES), codes(order().build()));
    }

    @Test
    @DisplayName("caps the number of distinct lines on an order")
    void capsLineCount() {
        var builder = order();
        for (int i = 0; i < OrderValidator.MAX_LINES + 1; i++) {
            builder.line("SKU-" + i, 1);
        }
        assertTrue(codes(builder.build()).contains(ValidationCode.TOO_MANY_LINES));
    }

    @Test
    @DisplayName("quantity must be between 1 and the per-line maximum")
    void quantityBounds() {
        assertEquals(Set.of(ValidationCode.INVALID_QUANTITY), codes(order().line(MILK, 0).build()));
        assertEquals(Set.of(ValidationCode.INVALID_QUANTITY), codes(order().line(MILK, -3).build()));
        assertEquals(Set.of(ValidationCode.INVALID_QUANTITY),
                codes(order().line(MILK, OrderValidator.MAX_QUANTITY_PER_LINE + 1).build()));
        assertTrue(codes(order().line(MILK, OrderValidator.MAX_QUANTITY_PER_LINE).build()).isEmpty());
    }

    @Test
    void rejectsBlankSku() {
        assertEquals(Set.of(ValidationCode.INVALID_SKU), codes(order().line("", 1).build()));
    }

    @Test
    void rejectsDuplicateSkus() {
        assertEquals(Set.of(ValidationCode.DUPLICATE_SKU), codes(order().line(MILK, 1).line(MILK, 2).build()));
    }

    @Test
    void rejectsProductsNotInTheCatalogue() {
        List<ValidationError> errors = validator.validate(order().line("UNICORN-STEAK", 1).build());
        assertEquals(1, errors.size());
        assertEquals(ValidationCode.UNKNOWN_PRODUCT, errors.get(0).code());
        assertTrue(errors.get(0).detail().contains("UNICORN-STEAK"));
    }

    @Test
    void requiresDeliveryDetails() {
        assertEquals(Set.of(ValidationCode.MISSING_DELIVERY), codes(order().line(MILK, 1).delivery(null).build()));
    }

    @Test
    void requiresRecipientAndAddress() {
        var request = order().line(MILK, 1).delivery(deliveryWith("", null, "SW1A 2AA", TOMORROW_9AM)).build();
        assertEquals(Set.of(ValidationCode.MISSING_RECIPIENT, ValidationCode.MISSING_ADDRESS), codes(request));
    }

    @Test
    @DisplayName("accepts UK postcodes in common formats and rejects anything else")
    void validatesUkPostcode() {
        for (String ok : List.of("SW1A 2AA", "sw1a2aa", "M1 1AE", "B33 8TH", "EC1A 1BB")) {
            var request = order().line(MILK, 1).delivery(deliveryWith("A", "1 St", ok, TOMORROW_9AM)).build();
            assertTrue(codes(request).isEmpty(), ok + " should be valid");
        }
        for (String bad : List.of("12345", "SW1A", "", "ZZZ ZZZ")) {
            var request = order().line(MILK, 1).delivery(deliveryWith("A", "1 St", bad, TOMORROW_9AM)).build();
            assertEquals(Set.of(ValidationCode.INVALID_POSTCODE), codes(request), bad + " should be invalid");
        }
    }

    @Test
    @DisplayName("delivery slot must respect the minimum lead time")
    void slotNeedsLeadTime() {
        // Now is 10:00; minimum lead time is 2 hours.
        var tooSoon = deliveryWith("A", "1 St", "SW1A 2AA", LocalDateTime.of(2026, 12, 7, 11, 59));
        var justOk = deliveryWith("A", "1 St", "SW1A 2AA", LocalDateTime.of(2026, 12, 7, 12, 0));
        assertEquals(Set.of(ValidationCode.INVALID_DELIVERY_SLOT), codes(order().line(MILK, 1).delivery(tooSoon).build()));
        assertTrue(codes(order().line(MILK, 1).delivery(justOk).build()).isEmpty());
    }

    @Test
    @DisplayName("delivery slot cannot be booked beyond the booking window")
    void slotWithinBookingWindow() {
        var tooFar = deliveryWith("A", "1 St", "SW1A 2AA", LocalDateTime.of(2026, 12, 21, 10, 1));
        assertEquals(Set.of(ValidationCode.INVALID_DELIVERY_SLOT), codes(order().line(MILK, 1).delivery(tooFar).build()));
    }

    @Test
    @DisplayName("reports every problem at once rather than stopping at the first")
    void collectsAllErrors() {
        var request = order().customer(null).line(MILK, 0).line("NOPE", 1)
                .delivery(deliveryWith("A", "1 St", "bad", TOMORROW_9AM)).build();
        assertEquals(Set.of(ValidationCode.MISSING_CUSTOMER, ValidationCode.INVALID_QUANTITY,
                ValidationCode.UNKNOWN_PRODUCT, ValidationCode.INVALID_POSTCODE), codes(request));
    }
}
