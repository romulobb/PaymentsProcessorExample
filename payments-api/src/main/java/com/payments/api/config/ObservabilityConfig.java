package com.payments.api.config;

import io.micrometer.observation.ObservationPredicate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ObservabilityConfig {

    /**
     * El relay del outbox corre cada 500 ms: sin este filtro cada vuelta vacía sería una traza nueva en Jaeger.
     * Las publicaciones reales igual quedan trazadas, colgando de la request HTTP que creó el pago.
     */
    @Bean
    ObservationPredicate skipScheduledTaskObservations() {
        return (name, context) -> !name.startsWith("tasks.scheduled");
    }
}
