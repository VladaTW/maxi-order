package com.vld.grocery.fulfilment.domain;

import java.time.LocalDateTime;

/** Where and when to deliver. {@code slotStart} is local (UK) time, as the customer chose it. */
public record DeliveryDetails(String recipientName, String addressLine1, String postcode, LocalDateTime slotStart) {
}
