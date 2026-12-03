package com.sepaplatform.payment.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI paymentOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Payment Orchestrator API")
                .version("v1")
                .description("Accepts SEPA instant payments asynchronously (202). Safe to retry with the same Idempotency-Key. "
                        + "Errors are RFC 7807 application/problem+json."));
    }
}
