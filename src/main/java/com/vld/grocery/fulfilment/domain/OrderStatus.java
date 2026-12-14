package com.vld.grocery.fulfilment.domain;

/** Outcome of placing an order. */
public enum OrderStatus {
    /** Every line reserved in full. */
    CONFIRMED,
    /** Customer allowed partial fulfilment; at least one line is short or unavailable, at least one is reserved. */
    PARTIALLY_CONFIRMED,
    /** The request failed validation; nothing was checked or reserved. */
    REJECTED_INVALID,
    /** Not enough stock to proceed under the customer's partial-fulfilment choice; nothing reserved. */
    REJECTED_OUT_OF_STOCK,
    /** Stock looked available but could not be reserved (repeated contention or inventory outage); nothing held. */
    RESERVATION_FAILED;

    public boolean isAccepted() {
        return this == CONFIRMED || this == PARTIALLY_CONFIRMED;
    }
}
