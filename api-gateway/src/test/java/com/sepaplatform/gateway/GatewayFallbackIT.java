package com.sepaplatform.gateway;

import java.util.UUID;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest
@AutoConfigureWebTestClient
@Disabled
class GatewayFallbackIT extends AbstractGatewayIT {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        redisProperties(registry);
        // nothing listens on port 1: connection refused
        registry.add("gateway.upstream.ledger-url", () -> "http://127.0.0.1:1");
        registry.add("gateway.upstream.payments-url", () -> "http://127.0.0.1:1");
    }

    @Autowired WebTestClient client;

    @Test
    @Disabled
    void unreachableUpstreamYieldsACleanRetryable503() {
        client.mutateWith(jwt("user-" + UUID.randomUUID(), "accounts:read")).get()
                .uri("/api/v1/accounts/NL91ABNA0417164300").exchange()
                .expectStatus().isEqualTo(503)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectHeader().valueEquals("Retry-After", "5")
                .expectBody().jsonPath("$.code").isEqualTo("upstream-unavailable");
    }

    @Test
    @Disabled
    void failedPaymentPostIsNeverReplayedByTheGateway() {
        client.mutateWith(jwt("user-" + UUID.randomUUID(), "payments:write")).post().uri("/api/v1/payments")
                .contentType(MediaType.APPLICATION_JSON).bodyValue("{}").exchange()
                .expectStatus().isEqualTo(503)
                .expectBody().jsonPath("$.code").isEqualTo("upstream-unavailable");
    }
}
