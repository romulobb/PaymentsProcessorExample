package com.payments.fraud.rules;

import com.payments.events.PaymentCreatedEvent;

import java.util.Optional;

/** Una regla antifraude. Devuelve el motivo de rechazo, o vacío si el pago pasa la regla. */
public interface FraudRule {

    Optional<String> evaluate(PaymentCreatedEvent payment);
}
