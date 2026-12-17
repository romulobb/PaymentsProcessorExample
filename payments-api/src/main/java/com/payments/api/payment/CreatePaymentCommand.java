package com.payments.api.payment;

import java.math.BigDecimal;

/** Datos ya validados para crear un pago (independiente del DTO HTTP). */
public record CreatePaymentCommand(
        BigDecimal amount,
        String currency,
        String payerId,
        String merchantId,
        String description) {
}
