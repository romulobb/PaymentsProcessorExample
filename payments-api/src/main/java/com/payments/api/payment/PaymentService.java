package com.payments.api.payment;

import com.payments.api.outbox.OutboxService;
import com.payments.events.FraudDecision;
import com.payments.events.FraudDecisionEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final PaymentRepository repository;
    private final OutboxService outbox;
    private final RequestHasher hasher;
    private final TransactionTemplate transactionTemplate;

    public PaymentService(PaymentRepository repository, OutboxService outbox, RequestHasher hasher,
                          TransactionTemplate transactionTemplate) {
        this.repository = repository;
        this.outbox = outbox;
        this.hasher = hasher;
        this.transactionTemplate = transactionTemplate;
    }

    /**
     * Crea un pago de forma idempotente. El pago y el evento PaymentCreated se guardan en la misma
     * transacción (patrón outbox), así nunca queda un pago sin su evento ni un evento sin su pago.
     */
    public PaymentResult create(String idempotencyKey, CreatePaymentCommand command) {
        String requestHash = hasher.hash(command);

        var existing = repository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return replay(existing.get(), idempotencyKey, requestHash);
        }

        try {
            Payment created = transactionTemplate.execute(status -> {
                Payment payment = repository.saveAndFlush(Payment.create(idempotencyKey, requestHash, command));
                outbox.enqueuePaymentCreated(payment);
                return payment;
            });
            log.info("Pago {} creado en estado {}", created.getId(), created.getStatus());
            return new PaymentResult(created, false);
        } catch (DataIntegrityViolationException e) {
            // Carrera: otra request con la misma key se insertó entre el find y el insert.
            log.info("Idempotency-Key {} insertada en paralelo, se devuelve el pago existente", idempotencyKey);
            Payment winner = repository.findByIdempotencyKey(idempotencyKey).orElseThrow(() -> e);
            return replay(winner, idempotencyKey, requestHash);
        }
    }

    @Transactional(readOnly = true)
    public Payment get(UUID id) {
        return repository.findById(id).orElseThrow(() -> new PaymentNotFoundException(id));
    }

    /** Aplica la decisión de fraud-service. Es idempotente: un pago ya decidido no se modifica. */
    @Transactional
    public void applyFraudDecision(FraudDecisionEvent event) {
        Payment payment = repository.findById(event.paymentId())
                .orElseThrow(() -> new PaymentNotFoundException(event.paymentId()));

        boolean changed = event.decision() == FraudDecision.APPROVED
                ? payment.approve()
                : payment.reject(event.reason());

        if (changed) {
            log.info("Pago {} pasó a {}", payment.getId(), payment.getStatus());
        } else {
            log.info("Decisión duplicada para el pago {} (ya estaba en {}), se ignora",
                    payment.getId(), payment.getStatus());
        }
    }

    private PaymentResult replay(Payment payment, String idempotencyKey, String requestHash) {
        if (!payment.getRequestHash().equals(requestHash)) {
            throw new IdempotencyKeyConflictException(idempotencyKey);
        }
        return new PaymentResult(payment, true);
    }
}
