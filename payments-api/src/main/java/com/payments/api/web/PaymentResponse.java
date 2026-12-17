package com.payments.api.web;

import com.payments.api.payment.Payment;
import com.payments.api.payment.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentResponse(
        UUID id,
        PaymentStatus status,
        BigDecimal amount,
        String currency,
        String payerId,
        String merchantId,
        String description,
        String rejectionReason,
        Instant createdAt,
        Instant updatedAt) {

    public static PaymentResponse from(Payment p) {
        return new PaymentResponse(p.getId(), p.getStatus(), p.getAmount(), p.getCurrency(), p.getPayerId(),
                p.getMerchantId(), p.getDescription(), p.getRejectionReason(), p.getCreatedAt(), p.getUpdatedAt());
    }
}
