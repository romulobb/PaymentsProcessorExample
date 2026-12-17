package com.payments.api.payment;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentTest {

    private static final CreatePaymentCommand COMMAND =
            new CreatePaymentCommand(new BigDecimal("100.00"), "ARS", "payer-1", "merchant-1", null);

    @Test
    void newPaymentStartsAsPending() {
        Payment payment = Payment.create("key-1", "hash", COMMAND);

        assertThat(payment.getId()).isNotNull();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(payment.getCreatedAt()).isEqualTo(payment.getUpdatedAt());
    }

    @Test
    void approveMovesPendingToApproved() {
        Payment payment = Payment.create("key-1", "hash", COMMAND);

        assertThat(payment.approve()).isTrue();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.APPROVED);
    }

    @Test
    void rejectStoresTheReason() {
        Payment payment = Payment.create("key-1", "hash", COMMAND);

        assertThat(payment.reject("AMOUNT_LIMIT_EXCEEDED")).isTrue();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REJECTED);
        assertThat(payment.getRejectionReason()).isEqualTo("AMOUNT_LIMIT_EXCEEDED");
    }

    @Test
    void aDecidedPaymentIgnoresLaterDecisions() {
        Payment payment = Payment.create("key-1", "hash", COMMAND);
        payment.approve();

        assertThat(payment.reject("LATE")).isFalse();
        assertThat(payment.approve()).isFalse();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.APPROVED);
        assertThat(payment.getRejectionReason()).isNull();
    }
}
