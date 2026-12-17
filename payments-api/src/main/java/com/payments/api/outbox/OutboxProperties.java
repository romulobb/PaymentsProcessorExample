package com.payments.api.outbox;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * @param pollInterval cada cuánto el relay busca eventos pendientes
 * @param batchSize    cuántos eventos publica por vuelta
 * @param maxAttempts  intentos antes de dejar el evento para revisión manual
 */
@ConfigurationProperties(prefix = "payments.outbox")
public record OutboxProperties(Duration pollInterval, int batchSize, int maxAttempts) {
}
