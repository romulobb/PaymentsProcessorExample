package com.payments.events;

public enum FraudDecision {
    APPROVED,
    REJECTED;

    /** Tipo de evento que se envía en el header {@link EventHeaders#EVENT_TYPE}. */
    public String eventType() {
        return this == APPROVED ? "PaymentApproved" : "PaymentRejected";
    }
}
