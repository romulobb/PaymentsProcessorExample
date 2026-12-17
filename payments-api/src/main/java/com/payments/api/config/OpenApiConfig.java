package com.payments.api.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI paymentsOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Payments API")
                .version("v1")
                .description("Alta y consulta de pagos con idempotencia. El resultado antifraude llega "
                        + "de forma asíncrona por Kafka."));
    }
}
