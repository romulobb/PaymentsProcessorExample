package com.payments.fraud.rules;

import com.payments.events.FraudDecision;
import com.payments.events.FraudDecisionEvent;
import com.payments.events.PaymentCreatedEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class FraudEngineTest {

    private static final FraudRulesProperties PROPERTIES = new FraudRulesProperties(
            new BigDecimal("10000"), Set.of("ARS", "USD"), Set.of("payer-blocked"), Set.of("merchant-blocked"));

    private final FraudEngine engine = new FraudEngine(List.of(
            new MaxAmountRule(PROPERTIES),
            new SupportedCurrencyRule(PROPERTIES),
            new BlocklistRule(PROPERTIES)));

    @Test
    void approvesAPaymentThatPassesEveryRule() {
        PaymentCreatedEvent payment = payment("1500.00", "ARS", "customer-42", "merchant-7");

        FraudDecisionEvent decision = engine.evaluate(payment);

        assertThat(decision.decision()).isEqualTo(FraudDecision.APPROVED);
        assertThat(decision.paymentId()).isEqualTo(payment.paymentId());
        assertThat(decision.reason()).isNull();
    }

    @ParameterizedTest(name = "{0} {1} {2} {3} -> {4}")
    @CsvSource({
            "10000.01, ARS, customer-42,   merchant-7,       AMOUNT_LIMIT_EXCEEDED",
            "100.00,   JPY, customer-42,   merchant-7,       UNSUPPORTED_CURRENCY",
            "100.00,   USD, payer-blocked, merchant-7,       PAYER_BLOCKED",
            "100.00,   USD, customer-42,   merchant-blocked, MERCHANT_BLOCKED"
    })
    void rejectsWithTheReasonOfTheFailingRule(String amount, String currency, String payer, String merchant,
                                              String reason) {
        FraudDecisionEvent decision = engine.evaluate(payment(amount, currency, payer, merchant));

        assertThat(decision.decision()).isEqualTo(FraudDecision.REJECTED);
        assertThat(decision.reason()).isEqualTo(reason);
    }

    @Test
    void theFirstFailingRuleWins() {
        FraudDecisionEvent decision = engine.evaluate(payment("50000", "JPY", "payer-blocked", "merchant-7"));

        assertThat(decision.reason()).isEqualTo(MaxAmountRule.REASON);
    }

    @Test
    void amountEqualToTheLimitIsAllowed() {
        assertThat(engine.evaluate(payment("10000.00", "ARS", "c", "m")).decision())
                .isEqualTo(FraudDecision.APPROVED);
    }

    static PaymentCreatedEvent payment(String amount, String currency, String payer, String merchant) {
        return new PaymentCreatedEvent(UUID.randomUUID(), UUID.randomUUID(), new BigDecimal(amount), currency, payer,
                merchant, Instant.now());
    }
}
