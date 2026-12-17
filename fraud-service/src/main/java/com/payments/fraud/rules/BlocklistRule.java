package com.payments.fraud.rules;

import com.payments.events.PaymentCreatedEvent;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.Set;

@Component
@Order(3)
public class BlocklistRule implements FraudRule {

    public static final String PAYER_REASON = "PAYER_BLOCKED";
    public static final String MERCHANT_REASON = "MERCHANT_BLOCKED";

    private final Set<String> blockedPayers;
    private final Set<String> blockedMerchants;

    public BlocklistRule(FraudRulesProperties properties) {
        this.blockedPayers = properties.blockedPayers();
        this.blockedMerchants = properties.blockedMerchants();
    }

    @Override
    public Optional<String> evaluate(PaymentCreatedEvent payment) {
        if (blockedPayers.contains(payment.payerId())) {
            return Optional.of(PAYER_REASON);
        }
        if (blockedMerchants.contains(payment.merchantId())) {
            return Optional.of(MERCHANT_REASON);
        }
        return Optional.empty();
    }
}
