package com.payments.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Publicado por payments-api (vía outbox) cuando se registra un pago nuevo. */
public record PaymentCreatedEvent(
        UUID eventId,
        UUID paymentId,
        BigDecimal amount,
        String currency,
        String payerId,
        String merchantId,
        Instant createdAt) {

    public static final String TYPE = "PaymentCreated";
}
