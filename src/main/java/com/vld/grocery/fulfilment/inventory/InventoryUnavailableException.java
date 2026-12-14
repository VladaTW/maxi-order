package com.vld.grocery.fulfilment.inventory;

/** The stock system could not be reached or timed out. Not retried in-line: see OrderFulfilmentService. */
public class InventoryUnavailableException extends RuntimeException {

    public InventoryUnavailableException(String message) {
        super(message);
    }

    public InventoryUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
