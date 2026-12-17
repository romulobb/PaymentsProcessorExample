package com.payments.api.payment;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class RequestHasherTest {

    private final RequestHasher hasher = new RequestHasher();

    @Test
    void equivalentAmountsProduceTheSameHash() {
        var a = new CreatePaymentCommand(new BigDecimal("10.0"), "ARS", "p", "m", null);
        var b = new CreatePaymentCommand(new BigDecimal("10.00"), "ARS", "p", "m", null);

        assertThat(hasher.hash(a)).isEqualTo(hasher.hash(b)).hasSize(64);
    }

    @Test
    void anyChangeInTheRequestChangesTheHash() {
        var base = new CreatePaymentCommand(new BigDecimal("10.00"), "ARS", "p", "m", "desc");
        var otherAmount = new CreatePaymentCommand(new BigDecimal("10.01"), "ARS", "p", "m", "desc");
        var otherMerchant = new CreatePaymentCommand(new BigDecimal("10.00"), "ARS", "p", "m2", "desc");

        assertThat(hasher.hash(base))
                .isNotEqualTo(hasher.hash(otherAmount))
                .isNotEqualTo(hasher.hash(otherMerchant));
    }
}
