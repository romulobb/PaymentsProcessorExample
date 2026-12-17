package com.payments.fraud.config;

import com.payments.events.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;
import tools.jackson.core.JacksonException;

@Configuration
public class KafkaConfig {

    static final int PARTITIONS = 3;

    @Bean
    NewTopic paymentsCreatedTopic() {
        return TopicBuilder.name(Topics.PAYMENTS_CREATED).partitions(PARTITIONS).replicas(1).build();
    }

    @Bean
    NewTopic paymentsCreatedDltTopic() {
        return TopicBuilder.name(Topics.PAYMENTS_CREATED_DLT).partitions(PARTITIONS).replicas(1).build();
    }

    @Bean
    NewTopic fraudDecisionsTopic() {
        return TopicBuilder.name(Topics.FRAUD_DECISIONS).partitions(PARTITIONS).replicas(1).build();
    }

    /** Reintentos con backoff exponencial y, al agotarse, envío a "payments.created-dlt". */
    @Bean
    DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafkaTemplate) {
        var backOff = new ExponentialBackOff(500L, 2.0);
        backOff.setMaxElapsedTime(10_000L);
        var handler = new DefaultErrorHandler(new DeadLetterPublishingRecoverer(kafkaTemplate), backOff);
        handler.addNotRetryableExceptions(JacksonException.class);
        return handler;
    }
}
