package com.payments.api.outbox;

import com.payments.events.EventHeaders;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Publica en Kafka los eventos pendientes del outbox. Garantiza entrega "at least once": si el proceso
 * se cae después de publicar pero antes de marcar el evento, se vuelve a publicar, por eso los
 * consumidores son idempotentes.
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final long SEND_TIMEOUT_SECONDS = 10;

    private final OutboxRepository repository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final OutboxProperties properties;
    private final Tracer tracer;
    private final Propagator propagator;

    public OutboxRelay(OutboxRepository repository, KafkaTemplate<String, String> kafkaTemplate,
                       OutboxProperties properties, Tracer tracer, Propagator propagator) {
        this.repository = repository;
        this.kafkaTemplate = kafkaTemplate;
        this.properties = properties;
        this.tracer = tracer;
        this.propagator = propagator;
    }

    @Scheduled(fixedDelayString = "${payments.outbox.poll-interval}")
    @Transactional
    public void publishPending() {
        List<OutboxEvent> batch = repository.lockPendingBatch(properties.batchSize(), properties.maxAttempts());
        for (OutboxEvent event : batch) {
            publish(event);
        }
    }

    private void publish(OutboxEvent event) {
        // Continúa la traza de la request HTTP original (guardada en el outbox) en vez de abrir una nueva
        Span span = spanBuilderFor(event).name("outbox publish " + event.getTopic()).start();
        try (Tracer.SpanInScope ignored = tracer.withSpan(span)) {
            var record = new ProducerRecord<>(event.getTopic(), event.getAggregateId().toString(), event.getPayload());
            record.headers().add(EventHeaders.EVENT_TYPE, event.getEventType().getBytes(StandardCharsets.UTF_8));
            record.headers().add(EventHeaders.EVENT_ID, event.getId().toString().getBytes(StandardCharsets.UTF_8));

            kafkaTemplate.send(record).get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            event.markPublished();
            log.debug("Evento {} ({}) publicado en {}", event.getId(), event.getEventType(), event.getTopic());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            event.markFailed("interrumpido");
        } catch (Exception e) {
            span.error(e);
            event.markFailed(e.getMessage());
            log.warn("No se pudo publicar el evento {} (intento {}): {}", event.getId(), event.getAttempts(),
                    e.getMessage());
        } finally {
            span.end();
        }
    }

    private Span.Builder spanBuilderFor(OutboxEvent event) {
        if (event.getTraceparent() == null) {
            return tracer.spanBuilder();
        }
        Map<String, String> carrier = Map.of(OutboxService.TRACEPARENT, event.getTraceparent());
        return propagator.extract(carrier, Map::get);
    }
}
