package com.payments.api;

import com.payments.api.outbox.OutboxRepository;
import com.payments.api.payment.CreatePaymentCommand;
import com.payments.api.payment.PaymentRepository;
import com.payments.api.payment.PaymentService;
import com.payments.api.payment.PaymentStatus;
import com.payments.api.support.ContainersConfig;
import com.payments.api.web.PaymentController;
import com.payments.events.EventHeaders;
import com.payments.events.FraudDecisionEvent;
import com.payments.events.Topics;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.kafka.autoconfigure.KafkaConnectionDetails;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Prueba de punta a punta del servicio contra PostgreSQL y Kafka reales (Testcontainers):
 * HTTP → base + outbox → Kafka, y decisión antifraude por Kafka → estado del pago.
 */
@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureTracing
@ActiveProfiles("it")
@Import(ContainersConfig.class)
class PaymentsFlowIT {

    @Autowired
    private MockMvcTester mvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private PaymentRepository paymentRepository;
    @Autowired
    private OutboxRepository outboxRepository;
    @Autowired
    private PaymentService paymentService;
    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;
    @Autowired
    private KafkaConnectionDetails kafkaConnection;

    @Test
    void paymentIsPublishedThroughTheOutboxWithTraceContextAndUpdatedByTheFraudDecision() throws Exception {
        try (KafkaConsumer<String, String> consumer = consumer(Topics.PAYMENTS_CREATED)) {
            String key = UUID.randomUUID().toString();
            MvcTestResult created = createPayment(key, "1500.00");
            assertThat(created).hasStatus(HttpStatus.CREATED);
            UUID paymentId = UUID.fromString(json(created).get("id").asString());

            // 1. El relay publica PaymentCreated con el paymentId como key y el contexto de traza en los headers
            ConsumerRecord<String, String> record = awaitRecord(consumer, paymentId.toString());
            assertThat(header(record, EventHeaders.EVENT_TYPE)).isEqualTo("PaymentCreated");
            assertThat(header(record, "traceparent")).isNotBlank();
            assertThat(objectMapper.readTree(record.value()).get("paymentId").asString())
                    .isEqualTo(paymentId.toString());
            await().untilAsserted(() -> assertThat(outboxRepository.countByPublishedAtIsNull()).isZero());

            // 2. Llega la decisión de fraud-service y el pago pasa a APPROVED
            kafkaTemplate.send(Topics.FRAUD_DECISIONS, paymentId.toString(),
                    objectMapper.writeValueAsString(FraudDecisionEvent.approved(paymentId)));

            await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                    assertThat(paymentRepository.findById(paymentId).orElseThrow().getStatus())
                            .isEqualTo(PaymentStatus.APPROVED));

            assertThat(mvc.get().uri("/api/v1/payments/{id}", paymentId))
                    .hasStatusOk()
                    .bodyJson()
                    .hasPathSatisfying("$.status", s -> assertThat(s).asString().isEqualTo("APPROVED"));
        }
    }

    @Test
    void retryingWithTheSameIdempotencyKeyDoesNotDuplicateThePayment() throws Exception {
        String key = UUID.randomUUID().toString();

        MvcTestResult first = createPayment(key, "200.00");
        MvcTestResult retry = createPayment(key, "200.00");
        MvcTestResult otherBody = createPayment(key, "999.00");

        assertThat(first).hasStatus(HttpStatus.CREATED);
        assertThat(retry).hasStatusOk().hasHeader(PaymentController.IDEMPOTENT_REPLAYED, "true");
        assertThat(otherBody).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(json(retry).get("id")).isEqualTo(json(first).get("id"));
        assertThat(paymentRepository.findByIdempotencyKey(key)).isPresent();
    }

    @Test
    void concurrentRequestsWithTheSameKeyCreateASinglePayment() throws Exception {
        String key = UUID.randomUUID().toString();
        var command = new CreatePaymentCommand(new BigDecimal("50.00"), "USD", "payer-c", "merchant-c", null);
        long paymentsBefore = paymentRepository.count();

        List<Callable<UUID>> calls = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            calls.add(() -> paymentService.create(key, command).payment().getId());
        }
        Set<UUID> ids = new HashSet<>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (Future<UUID> future : executor.invokeAll(calls)) {
                ids.add(future.get());
            }
        }

        assertThat(ids).hasSize(1);
        assertThat(paymentRepository.count()).isEqualTo(paymentsBefore + 1);
    }

    private MvcTestResult createPayment(String idempotencyKey, String amount) {
        String body = """
                {"amount": %s, "currency": "ARS", "payerId": "customer-42", "merchantId": "merchant-7"}
                """.formatted(amount);
        return mvc.post().uri("/api/v1/payments")
                .header(PaymentController.IDEMPOTENCY_KEY, idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    private JsonNode json(MvcTestResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private KafkaConsumer<String, String> consumer(String topic) {
        var consumer = new KafkaConsumer<String, String>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, String.join(",", kafkaConnection.getBootstrapServers()),
                ConsumerConfig.GROUP_ID_CONFIG, "it-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest"),
                new StringDeserializer(), new StringDeserializer());
        consumer.subscribe(List.of(topic));
        return consumer;
    }

    private static ConsumerRecord<String, String> awaitRecord(KafkaConsumer<String, String> consumer, String key) {
        List<ConsumerRecord<String, String>> found = new ArrayList<>();
        await().atMost(Duration.ofSeconds(30)).until(() -> {
            consumer.poll(Duration.ofMillis(500)).forEach(r -> {
                if (key.equals(r.key())) {
                    found.add(r);
                }
            });
            return !found.isEmpty();
        });
        return found.getFirst();
    }

    private static String header(ConsumerRecord<String, String> record, String name) {
        var header = record.headers().lastHeader(name);
        return header == null ? null : new String(header.value(), StandardCharsets.UTF_8);
    }
}
