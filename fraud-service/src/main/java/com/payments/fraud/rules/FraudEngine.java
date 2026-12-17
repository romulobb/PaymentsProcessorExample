package com.payments.fraud.rules;

import com.payments.events.FraudDecisionEvent;
import com.payments.events.PaymentCreatedEvent;
import io.micrometer.observation.annotation.Observed;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/** Evalúa las reglas en orden; la primera que falla define el motivo de rechazo. */
@Service
public class FraudEngine {

    private final List<FraudRule> rules;

    public FraudEngine(List<FraudRule> rules) {
        this.rules = List.copyOf(rules);
    }

    @Observed(name = "fraud.evaluate", contextualName = "fraud-evaluate")
    public FraudDecisionEvent evaluate(PaymentCreatedEvent payment) {
        return rules.stream()
                .map(rule -> rule.evaluate(payment))
                .flatMap(Optional::stream)
                .findFirst()
                .map(reason -> FraudDecisionEvent.rejected(payment.paymentId(), reason))
                .orElseGet(() -> FraudDecisionEvent.approved(payment.paymentId()));
    }
}
