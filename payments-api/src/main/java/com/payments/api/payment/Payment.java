package com.payments.api.payment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payments")
public class Payment {

    @Id
    private UUID id;

    @Column(name = "idempotency_key", nullable = false, updatable = false)
    private String idempotencyKey;

    @Column(name = "request_hash", nullable = false, updatable = false)
    private String requestHash;

    @Column(nullable = false, precision = 17, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "payer_id", nullable = false)
    private String payerId;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentStatus status;

    @Column(name = "rejection_reason")
    private String rejectionReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Bloqueo optimista: evita que dos decisiones concurrentes pisen el estado. */
    @Version
    private long version;

    protected Payment() {
        // JPA
    }

    private Payment(UUID id, String idempotencyKey, String requestHash, BigDecimal amount, String currency,
                    String payerId, String merchantId, String description, Instant now) {
        this.id = id;
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
        this.amount = amount;
        this.currency = currency;
        this.payerId = payerId;
        this.merchantId = merchantId;
        this.description = description;
        this.status = PaymentStatus.PENDING;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static Payment create(String idempotencyKey, String requestHash, CreatePaymentCommand command) {
        return new Payment(UUID.randomUUID(), idempotencyKey, requestHash, command.amount(), command.currency(),
                command.payerId(), command.merchantId(), command.description(), Instant.now());
    }

    /**
     * Aplica la decisión antifraude. Sólo un pago PENDING puede cambiar de estado; si ya fue decidido,
     * la llamada no hace nada (el consumidor es idempotente ante mensajes duplicados).
     *
     * @return true si el estado cambió
     */
    public boolean approve() {
        if (status != PaymentStatus.PENDING) {
            return false;
        }
        status = PaymentStatus.APPROVED;
        updatedAt = Instant.now();
        return true;
    }

    public boolean reject(String reason) {
        if (status != PaymentStatus.PENDING) {
            return false;
        }
        status = PaymentStatus.REJECTED;
        rejectionReason = reason;
        updatedAt = Instant.now();
        return true;
    }

    public UUID getId() {
        return id;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public String getPayerId() {
        return payerId;
    }

    public String getMerchantId() {
        return merchantId;
    }

    public String getDescription() {
        return description;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public String getRejectionReason() {
        return rejectionReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
