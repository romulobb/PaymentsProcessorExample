package com.payments.events;

/** Headers propios que viajan en cada record de Kafka (además de traceparent, que agrega OpenTelemetry). */
public final class EventHeaders {

    public static final String EVENT_TYPE = "eventType";
    public static final String EVENT_ID = "eventId";

    private EventHeaders() {
    }
}
