package com.vld.grocery.fulfilment.validation;

import com.vld.grocery.fulfilment.catalog.ProductCatalog;
import com.vld.grocery.fulfilment.domain.DeliveryDetails;
import com.vld.grocery.fulfilment.domain.OrderLineRequest;
import com.vld.grocery.fulfilment.domain.OrderRequest;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Checks that a request is well formed and refers to real products. Collects every problem rather than
 * stopping at the first, so a customer can fix their basket in one go.
 * Availability is not a validation concern: it is checked later, against live stock.
 */
public final class OrderValidator {

    public static final int MAX_LINES = 100;
    public static final int MAX_QUANTITY_PER_LINE = 99;
    public static final Duration MIN_LEAD_TIME = Duration.ofHours(2);
    public static final Duration BOOKING_WINDOW = Duration.ofDays(14);

    /** UK postcode, outward + inward code, space optional. */
    private static final Pattern UK_POSTCODE =
        Pattern.compile("^(GIR ?0AA|[A-PR-UWYZ][0-9][0-9A-HJKPSTUW]? ?[0-9][ABD-HJLNP-UW-Z]{2}"
                + "|[A-PR-UWYZ][A-HK-Y][0-9][0-9ABEHMNPRVWXY]? ?[0-9][ABD-HJLNP-UW-Z]{2})$",
            Pattern.CASE_INSENSITIVE);

    private final ProductCatalog catalog;
    private final Clock clock;

    public OrderValidator(ProductCatalog catalog, Clock clock) {
        this.catalog = catalog;
        this.clock = clock;
    }

    public List<ValidationError> validate(OrderRequest request) {
        List<ValidationError> errors = new ArrayList<>();
        if (isBlank(request.customerId())) {
            errors.add(new ValidationError(ValidationCode.MISSING_CUSTOMER, "customerId is required"));
        }
        validateLines(request.lines(), errors);
        validateDelivery(request.delivery(), errors);
        return List.copyOf(errors);
    }

    private void validateLines(List<OrderLineRequest> lines, List<ValidationError> errors) {
        if (lines.isEmpty()) {
            errors.add(new ValidationError(ValidationCode.NO_LINES, "order must contain at least one line"));
            return;
        }
        if (lines.size() > MAX_LINES) {
            errors.add(new ValidationError(ValidationCode.TOO_MANY_LINES,
                "order has " + lines.size() + " lines; maximum is " + MAX_LINES));
            return; // don't bother looking up hundreds of SKUs
        }
        Set<String> seen = new HashSet<>();
        for (OrderLineRequest line : lines) {
            if (isBlank(line.sku())) {
                errors.add(new ValidationError(ValidationCode.INVALID_SKU, "line has no SKU"));
                continue;
            }
            if (!seen.add(line.sku())) {
                errors.add(new ValidationError(ValidationCode.DUPLICATE_SKU, line.sku() + " appears more than once"));
            }
            if (line.quantity() < 1 || line.quantity() > MAX_QUANTITY_PER_LINE) {
                errors.add(new ValidationError(ValidationCode.INVALID_QUANTITY,
                    line.sku() + " quantity " + line.quantity() + " must be 1-" + MAX_QUANTITY_PER_LINE));
            }
            if (catalog.findBySku(line.sku()).isEmpty()) {
                errors.add(new ValidationError(ValidationCode.UNKNOWN_PRODUCT, line.sku() + " is not a known product"));
            }
        }
    }

    private void validateDelivery(DeliveryDetails delivery, List<ValidationError> errors) {
        if (delivery == null) {
            errors.add(new ValidationError(ValidationCode.MISSING_DELIVERY, "delivery details are required"));
            return;
        }
        if (isBlank(delivery.recipientName())) {
            errors.add(new ValidationError(ValidationCode.MISSING_RECIPIENT, "recipient name is required"));
        }
        if (isBlank(delivery.addressLine1())) {
            errors.add(new ValidationError(ValidationCode.MISSING_ADDRESS, "address line 1 is required"));
        }
        if (delivery.postcode() == null || !UK_POSTCODE.matcher(delivery.postcode().trim()).matches()) {
            errors.add(new ValidationError(ValidationCode.INVALID_POSTCODE, "'" + delivery.postcode() + "' is not a valid UK postcode"));
        }
        validateSlot(delivery.slotStart(), errors);
    }

    private void validateSlot(LocalDateTime slot, List<ValidationError> errors) {
        LocalDateTime now = LocalDateTime.now(clock);
        if (slot == null) {
            errors.add(new ValidationError(ValidationCode.INVALID_DELIVERY_SLOT, "a delivery slot is required"));
        } else if (slot.isBefore(now.plus(MIN_LEAD_TIME))) {
            errors.add(new ValidationError(ValidationCode.INVALID_DELIVERY_SLOT,
                "slot " + slot + " is less than " + MIN_LEAD_TIME.toHours() + " hours away"));
        } else if (slot.isAfter(now.plus(BOOKING_WINDOW))) {
            errors.add(new ValidationError(ValidationCode.INVALID_DELIVERY_SLOT,
                "slot " + slot + " is more than " + BOOKING_WINDOW.toDays() + " days ahead"));
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
