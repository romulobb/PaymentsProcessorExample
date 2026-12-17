package com.payments.fraud.rules;

import com.payments.events.PaymentCreatedEvent;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Optional;

@Component
@Order(1)
public class MaxAmountRule implements FraudRule {

    public static final String REASON = "AMOUNT_LIMIT_EXCEEDED";

    private final BigDecimal maxAmount;

    public MaxAmountRule(FraudRulesProperties properties) {
        this.maxAmount = properties.maxAmount();
    }

    @Override
    public Optional<String> evaluate(PaymentCreatedEvent payment) {
        return payment.amount().compareTo(maxAmount) > 0 ? Optional.of(REASON) : Optional.empty();
    }
}
