package com.payments.api.payment;

import com.payments.api.outbox.OutboxService;
import com.payments.events.FraudDecisionEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    private static final String KEY = "idem-123";
    private static final CreatePaymentCommand COMMAND =
            new CreatePaymentCommand(new BigDecimal("1500.00"), "ARS", "payer-1", "merchant-1", "Pedido #1");

    @Mock
    private PaymentRepository repository;
    @Mock
    private OutboxService outbox;
    @Mock
    private TransactionTemplate transactionTemplate;
    @Spy
    private RequestHasher hasher = new RequestHasher();

    @InjectMocks
    private PaymentService service;

    @BeforeEach
    void runTransactionCallbacksInline() {
        lenient().when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(null);
        });
    }

    @Test
    void createsPaymentAndEnqueuesEventInTheSameTransaction() {
        when(repository.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        PaymentResult result = service.create(KEY, COMMAND);

        assertThat(result.replayed()).isFalse();
        assertThat(result.payment().getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(result.payment().getIdempotencyKey()).isEqualTo(KEY);
        verify(outbox).enqueuePaymentCreated(result.payment());
    }

    @Test
    void sameKeyAndSameBodyReturnsTheOriginalPayment() {
        Payment existing = Payment.create(KEY, hasher.hash(COMMAND), COMMAND);
        when(repository.findByIdempotencyKey(KEY)).thenReturn(Optional.of(existing));

        PaymentResult result = service.create(KEY, COMMAND);

        assertThat(result.replayed()).isTrue();
        assertThat(result.payment()).isSameAs(existing);
        verify(repository, never()).saveAndFlush(any());
        verifyNoInteractions(outbox);
    }

    @Test
    void sameKeyWithDifferentBodyIsRejected() {
        Payment existing = Payment.create(KEY, "another-hash", COMMAND);
        when(repository.findByIdempotencyKey(KEY)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.create(KEY, COMMAND))
                .isInstanceOf(IdempotencyKeyConflictException.class)
                .hasMessageContaining(KEY);
    }

    @Test
    void concurrentInsertWithSameKeyFallsBackToTheWinner() {
        Payment winner = Payment.create(KEY, hasher.hash(COMMAND), COMMAND);
        when(repository.findByIdempotencyKey(KEY))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(winner));
        when(repository.saveAndFlush(any(Payment.class)))
                .thenThrow(new DataIntegrityViolationException("uk_payments_idempotency_key"));

        PaymentResult result = service.create(KEY, COMMAND);

        assertThat(result.replayed()).isTrue();
        assertThat(result.payment()).isSameAs(winner);
    }

    @Test
    void appliesApprovedDecision() {
        Payment payment = Payment.create(KEY, "hash", COMMAND);
        when(repository.findById(payment.getId())).thenReturn(Optional.of(payment));

        service.applyFraudDecision(FraudDecisionEvent.approved(payment.getId()));

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.APPROVED);
    }

    @Test
    void appliesRejectedDecisionWithReason() {
        Payment payment = Payment.create(KEY, "hash", COMMAND);
        when(repository.findById(payment.getId())).thenReturn(Optional.of(payment));

        service.applyFraudDecision(FraudDecisionEvent.rejected(payment.getId(), "PAYER_BLOCKED"));

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REJECTED);
        assertThat(payment.getRejectionReason()).isEqualTo("PAYER_BLOCKED");
    }

    @Test
    void decisionForUnknownPaymentFails() {
        var event = FraudDecisionEvent.approved(java.util.UUID.randomUUID());
        when(repository.findById(event.paymentId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.applyFraudDecision(event)).isInstanceOf(PaymentNotFoundException.class);
    }
}
