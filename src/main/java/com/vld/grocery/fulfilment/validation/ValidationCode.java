package com.vld.grocery.fulfilment.validation;

/** Machine-readable reasons an order request is invalid. */
public enum ValidationCode {
    MISSING_CUSTOMER,
    NO_LINES,
    TOO_MANY_LINES,
    INVALID_SKU,
    INVALID_QUANTITY,
    DUPLICATE_SKU,
    UNKNOWN_PRODUCT,
    MISSING_DELIVERY,
    MISSING_RECIPIENT,
    MISSING_ADDRESS,
    INVALID_POSTCODE,
    INVALID_DELIVERY_SLOT
}
