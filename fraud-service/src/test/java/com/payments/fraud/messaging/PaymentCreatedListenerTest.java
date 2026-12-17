package com.payments.fraud.messaging;

import com.payments.events.EventHeaders;
import com.payments.events.FraudDecisionEvent;
import com.payments.events.PaymentCreatedEvent;
import com.payments.events.Topics;
import com.payments.fraud.rules.FraudEngine;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentCreatedListenerTest {

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @Mock
    private FraudEngine fraudEngine;
    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    @Test
    @SuppressWarnings("unchecked")
    void publishesTheDecisionKeyedByPaymentIdWithItsEventType() throws Exception {
        var listener = new PaymentCreatedListener(fraudEngine, kafkaTemplate, objectMapper);
        var payment = new PaymentCreatedEvent(UUID.randomUUID(), UUID.randomUUID(), new BigDecimal("20000"), "ARS",
                "customer-42", "merchant-7", Instant.now());
        when(fraudEngine.evaluate(payment))
                .thenReturn(FraudDecisionEvent.rejected(payment.paymentId(), "AMOUNT_LIMIT_EXCEEDED"));
        when(kafkaTemplate.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.completedFuture(new SendResult<>(null, null)));

        listener.onPaymentCreated(objectMapper.writeValueAsString(payment));

        ArgumentCaptor<ProducerRecord<String, String>> captor = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafkaTemplate).send(captor.capture());
        ProducerRecord<String, String> record = captor.getValue();
        assertThat(record.topic()).isEqualTo(Topics.FRAUD_DECISIONS);
        assertThat(record.key()).isEqualTo(payment.paymentId().toString());
        assertThat(new String(record.headers().lastHeader(EventHeaders.EVENT_TYPE).value(), StandardCharsets.UTF_8))
                .isEqualTo("PaymentRejected");
        assertThat(objectMapper.readValue(record.value(), FraudDecisionEvent.class).reason())
                .isEqualTo("AMOUNT_LIMIT_EXCEEDED");
    }

    @Test
    void malformedMessageFailsWithoutPublishing() {
        var listener = new PaymentCreatedListener(fraudEngine, kafkaTemplate, objectMapper);

        assertThatThrownBy(() -> listener.onPaymentCreated("{not json"))
                .isInstanceOf(JacksonException.class);
        verifyNoInteractions(fraudEngine, kafkaTemplate);
    }
}
