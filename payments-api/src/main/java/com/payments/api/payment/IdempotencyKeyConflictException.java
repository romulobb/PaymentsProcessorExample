package com.payments.api.payment;

/** Se reutilizó una Idempotency-Key con un cuerpo distinto al de la request original. */
public class IdempotencyKeyConflictException extends RuntimeException {

    public IdempotencyKeyConflictException(String idempotencyKey) {
        super("La Idempotency-Key '" + idempotencyKey + "' ya se usó con otro contenido");
    }
}
