package com.payments.events;

/** Nombres de topics de Kafka. Todos los mensajes usan el paymentId como key para preservar el orden por pago. */
public final class Topics {

    public static final String PAYMENTS_CREATED = "payments.created";
    public static final String FRAUD_DECISIONS = "payments.fraud-decisions";

    /** Dead Letter Topics: mismo nombre con el sufijo "-dlt" que usa por defecto Spring Kafka 4. */
    public static final String PAYMENTS_CREATED_DLT = PAYMENTS_CREATED + "-dlt";
    public static final String FRAUD_DECISIONS_DLT = FRAUD_DECISIONS + "-dlt";

    private Topics() {
    }
}
