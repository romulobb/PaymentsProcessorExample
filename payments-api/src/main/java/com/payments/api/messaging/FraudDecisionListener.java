package com.payments.api.messaging;

import com.payments.api.payment.PaymentService;
import com.payments.events.FraudDecisionEvent;
import com.payments.events.Topics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/** Consume PaymentApproved / PaymentRejected y actualiza el estado del pago. */
@Component
public class FraudDecisionListener {

    private static final Logger log = LoggerFactory.getLogger(FraudDecisionListener.class);

    private final PaymentService paymentService;
    private final ObjectMapper objectMapper;

    public FraudDecisionListener(PaymentService paymentService, ObjectMapper objectMapper) {
        this.paymentService = paymentService;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = Topics.FRAUD_DECISIONS)
    public void onDecision(String payload) {
        FraudDecisionEvent event = objectMapper.readValue(payload, FraudDecisionEvent.class);
        log.info("Decisión {} recibida para el pago {}", event.decision(), event.paymentId());
        paymentService.applyFraudDecision(event);
    }
}
