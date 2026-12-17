package com.payments.api.outbox;

import com.payments.api.payment.Payment;
import com.payments.events.PaymentCreatedEvent;
import com.payments.events.Topics;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class OutboxService {

    static final String TRACEPARENT = "traceparent";

    private final OutboxRepository repository;
    private final ObjectMapper objectMapper;
    private final Tracer tracer;
    private final Propagator propagator;

    public OutboxService(OutboxRepository repository, ObjectMapper objectMapper, Tracer tracer,
                         Propagator propagator) {
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.tracer = tracer;
        this.propagator = propagator;
    }

    /** Debe llamarse dentro de la transacción que crea el pago. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueuePaymentCreated(Payment payment) {
        var event = new PaymentCreatedEvent(UUID.randomUUID(), payment.getId(), payment.getAmount(),
                payment.getCurrency(), payment.getPayerId(), payment.getMerchantId(), payment.getCreatedAt());

        repository.save(new OutboxEvent(event.eventId(), "Payment", payment.getId(), PaymentCreatedEvent.TYPE,
                Topics.PAYMENTS_CREATED, objectMapper.writeValueAsString(event), currentTraceparent()));
    }

    private String currentTraceparent() {
        Span span = tracer.currentSpan();
        if (span == null) {
            return null;
        }
        Map<String, String> carrier = new HashMap<>();
        propagator.inject(span.context(), carrier, Map::put);
        return carrier.get(TRACEPARENT);
    }
}
