package com.payments.fraud.messaging;

import com.payments.events.EventHeaders;
import com.payments.events.FraudDecisionEvent;
import com.payments.events.PaymentCreatedEvent;
import com.payments.events.Topics;
import com.payments.fraud.rules.FraudEngine;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Consume PaymentCreated, evalúa las reglas y publica la decisión. El envío es síncrono: el offset sólo
 * se confirma si la decisión llegó a Kafka, así no se pierde ninguna.
 */
@Component
public class PaymentCreatedListener {

    private static final Logger log = LoggerFactory.getLogger(PaymentCreatedListener.class);
    private static final long SEND_TIMEOUT_SECONDS = 10;

    private final FraudEngine fraudEngine;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    public PaymentCreatedListener(FraudEngine fraudEngine, KafkaTemplate<String, String> kafkaTemplate,
                                  ObjectMapper objectMapper) {
        this.fraudEngine = fraudEngine;
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = Topics.PAYMENTS_CREATED)
    public void onPaymentCreated(String payload)
            throws ExecutionException, InterruptedException, TimeoutException {
        PaymentCreatedEvent payment = objectMapper.readValue(payload, PaymentCreatedEvent.class);
        FraudDecisionEvent decision = fraudEngine.evaluate(payment);
        log.info("Pago {} evaluado: {} {}", payment.paymentId(), decision.decision(),
                decision.reason() == null ? "" : "(" + decision.reason() + ")");

        var record = new ProducerRecord<>(Topics.FRAUD_DECISIONS, payment.paymentId().toString(),
                objectMapper.writeValueAsString(decision));
        record.headers().add(EventHeaders.EVENT_TYPE,
                decision.decision().eventType().getBytes(StandardCharsets.UTF_8));
        record.headers().add(EventHeaders.EVENT_ID, decision.eventId().toString().getBytes(StandardCharsets.UTF_8));

        kafkaTemplate.send(record).get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }
}
