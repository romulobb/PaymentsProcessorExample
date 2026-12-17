package com.payments.api.payment;

/**
 * Resultado de crear un pago.
 *
 * @param replayed true cuando la misma Idempotency-Key ya existía y se devuelve el pago original
 */
public record PaymentResult(Payment payment, boolean replayed) {
}
