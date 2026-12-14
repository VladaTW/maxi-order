package com.vld.grocery.fulfilment.domain;

/** Availability outcome of a single order line. */
public enum LineStatus {
    /** Requested quantity fully available. */
    ALLOCATED,
    /** Requested quantity partially available. */
    SHORT_ALLOCATED,
    /** None available. */
    UNAVAILABLE
}
