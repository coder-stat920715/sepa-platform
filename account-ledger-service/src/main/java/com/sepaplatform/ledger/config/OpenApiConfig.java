package com.sepaplatform.ledger.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI ledgerOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Account Ledger Service API")
                .version("v1")
                .description("IBAN accounts, balances and double-entry ledger postings for the SEPA instant payment platform. "
                        + "Errors are returned as RFC 7807 application/problem+json."));
    }
}
