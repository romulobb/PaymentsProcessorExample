package com.payments.fraud;

import com.payments.events.EventHeaders;
import com.payments.events.FraudDecision;
import com.payments.events.FraudDecisionEvent;
import com.payments.events.PaymentCreatedEvent;
import com.payments.events.Topics;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.kafka.autoconfigure.KafkaConnectionDetails;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** fraud-service contra un Kafka real: consume PaymentCreated y publica la decisión. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("it")
@Import(FraudServiceIT.Containers.class)
class FraudServiceIT {

    @TestConfiguration(proxyBeanMethods = false)
    static class Containers {
        @Bean
        @ServiceConnection
        KafkaContainer kafka() {
            return new KafkaContainer("apache/kafka:4.1.1");
        }
    }

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private KafkaConnectionDetails kafkaConnection;

    @Test
    void approvesARegularPaymentAndRejectsOneOverTheLimit() {
        try (var consumer = consumer(Topics.FRAUD_DECISIONS)) {
            PaymentCreatedEvent regular = payment("1500.00");
            PaymentCreatedEvent tooBig = payment("25000.00");
            publish(regular);
            publish(tooBig);

            ConsumerRecord<String, String> approved = awaitRecord(consumer, regular.paymentId().toString());
            ConsumerRecord<String, String> rejected = awaitRecord(consumer, tooBig.paymentId().toString());

            assertThat(header(approved, EventHeaders.EVENT_TYPE)).isEqualTo("PaymentApproved");
            assertThat(objectMapper.readValue(approved.value(), FraudDecisionEvent.class).decision())
                    .isEqualTo(FraudDecision.APPROVED);
            assertThat(header(rejected, EventHeaders.EVENT_TYPE)).isEqualTo("PaymentRejected");
            assertThat(objectMapper.readValue(rejected.value(), FraudDecisionEvent.class).reason())
                    .isEqualTo("AMOUNT_LIMIT_EXCEEDED");
        }
    }

    @Test
    void malformedMessagesGoToTheDeadLetterTopic() {
        try (var consumer = consumer(Topics.PAYMENTS_CREATED_DLT)) {
            String key = UUID.randomUUID().toString();
            kafkaTemplate.send(Topics.PAYMENTS_CREATED, key, "{esto no es json");

            ConsumerRecord<String, String> dead = awaitRecord(consumer, key);
            assertThat(dead.value()).isEqualTo("{esto no es json");
        }
    }

    private void publish(PaymentCreatedEvent event) {
        kafkaTemplate.send(Topics.PAYMENTS_CREATED, event.paymentId().toString(),
                objectMapper.writeValueAsString(event));
    }

    private static PaymentCreatedEvent payment(String amount) {
        return new PaymentCreatedEvent(UUID.randomUUID(), UUID.randomUUID(), new BigDecimal(amount), "ARS",
                "customer-42", "merchant-7", Instant.now());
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

    private final Map<String, ConsumerRecord<String, String>> received = new java.util.concurrent.ConcurrentHashMap<>();

    private ConsumerRecord<String, String> awaitRecord(KafkaConsumer<String, String> consumer, String key) {
        await().atMost(Duration.ofSeconds(30)).until(() -> {
            consumer.poll(Duration.ofMillis(500)).forEach(r -> received.put(r.key(), r));
            return received.containsKey(key);
        });
        return received.get(key);
    }

    private static String header(ConsumerRecord<String, String> record, String name) {
        var header = record.headers().lastHeader(name);
        return header == null ? null : new String(header.value(), StandardCharsets.UTF_8);
    }
}
