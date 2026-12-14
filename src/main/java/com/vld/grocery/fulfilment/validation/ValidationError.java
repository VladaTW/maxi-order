package com.vld.grocery.fulfilment.validation;

/** One validation problem: a stable code for clients plus detail for humans. */
public record ValidationError(ValidationCode code, String detail) {

    @Override
    public String toString() {
        return code + ": " + detail;
    }
}
