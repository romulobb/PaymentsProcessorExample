package com.payments.events;

import java.time.Instant;
import java.util.UUID;

/** Publicado por fraud-service con el resultado del análisis antifraude (PaymentApproved / PaymentRejected). */
public record FraudDecisionEvent(
        UUID eventId,
        UUID paymentId,
        FraudDecision decision,
        String reason,
        Instant decidedAt) {

    public static FraudDecisionEvent approved(UUID paymentId) {
        return new FraudDecisionEvent(UUID.randomUUID(), paymentId, FraudDecision.APPROVED, null, Instant.now());
    }

    public static FraudDecisionEvent rejected(UUID paymentId, String reason) {
        return new FraudDecisionEvent(UUID.randomUUID(), paymentId, FraudDecision.REJECTED, reason, Instant.now());
    }
}
