package com.payments.fraud.rules;

import com.payments.events.PaymentCreatedEvent;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.Set;

@Component
@Order(2)
public class SupportedCurrencyRule implements FraudRule {

    public static final String REASON = "UNSUPPORTED_CURRENCY";

    private final Set<String> supportedCurrencies;

    public SupportedCurrencyRule(FraudRulesProperties properties) {
        this.supportedCurrencies = properties.supportedCurrencies();
    }

    @Override
    public Optional<String> evaluate(PaymentCreatedEvent payment) {
        return supportedCurrencies.contains(payment.currency()) ? Optional.empty() : Optional.of(REASON);
    }
}
