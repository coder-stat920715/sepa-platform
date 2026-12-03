package com.sepaplatform.gateway;

import static org.assertj.core.api.Assertions.assertThat;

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
class GatewaySecurityAndRoutingIT extends AbstractGatewayIT {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        redisProperties(registry);
        registry.add("gateway.upstream.ledger-url", AbstractGatewayIT::upstreamUrl);
        registry.add("gateway.upstream.payments-url", AbstractGatewayIT::upstreamUrl);
    }

    @Autowired WebTestClient client;

    private static String user() {
        return "user-" + UUID.randomUUID();
    }

    @Test
    void requestWithoutTokenGets401ProblemJson() {
        client.get().uri("/api/v1/accounts/NL91ABNA0417164300").exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectHeader().exists("X-Correlation-ID")
                .expectBody().jsonPath("$.code").isEqualTo("unauthorized");
    }

    @Test
    void tokenWithoutTheRequiredScopeGets403() {
        client.mutateWith(jwt(user(), "payments:read")).post().uri("/api/v1/payments")
                .contentType(MediaType.APPLICATION_JSON).bodyValue("{}").exchange()
                .expectStatus().isForbidden()
                .expectBody().jsonPath("$.code").isEqualTo("forbidden");
    }

    @Test
    void authorisedPaymentRequestIsProxiedWithACorrelationId() {
        client.mutateWith(jwt(user(), "payments:write")).post().uri("/api/v1/payments")
                .contentType(MediaType.APPLICATION_JSON).bodyValue("{}").exchange()
                .expectStatus().isOk()
                .expectHeader().exists("X-Correlation-ID")
                .expectBody()
                .jsonPath("$.path").isEqualTo("/api/v1/payments")
                .jsonPath("$.method").isEqualTo("POST")
                .jsonPath("$.correlationId").isNotEmpty();
    }

    @Test
    void accountReadNeedsReadScopeAndIsProxied() {
        client.mutateWith(jwt(user(), "accounts:read")).get().uri("/api/v1/accounts/NL91ABNA0417164300").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.path").isEqualTo("/api/v1/accounts/NL91ABNA0417164300");
    }

    @Test
    void readScopeCannotModifyAccounts() {
        client.mutateWith(jwt(user(), "accounts:read")).post().uri("/api/v1/accounts/NL91ABNA0417164300/deposits")
                .contentType(MediaType.APPLICATION_JSON).bodyValue("{}").exchange()
                .expectStatus().isForbidden();
    }

    @Test
    void validClientCorrelationIdIsPreservedEndToEndWithoutDuplicateHeaders() {
        client.mutateWith(jwt(user(), "accounts:read")).get().uri("/api/v1/accounts/NL91ABNA0417164300")
                .header("X-Correlation-ID", "abc-123").exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals("X-Correlation-ID", "abc-123")   // exactly one value (deduped)
                .expectBody().jsonPath("$.correlationId").isEqualTo("abc-123");
    }

    @Test
    void unsafeCorrelationIdIsReplacedByAGeneratedUuid() {
        client.mutateWith(jwt(user(), "accounts:read")).get().uri("/api/v1/accounts/NL91ABNA0417164300")
                .header("X-Correlation-ID", "bad id with spaces").exchange()
                .expectStatus().isOk()
                .expectHeader().value("X-Correlation-ID", value -> {
                    assertThat(value).isNotEqualTo("bad id with spaces");
                    assertThat(UUID.fromString(value)).isNotNull();
                });
    }

    @Test
    void cookiesAreNotForwardedUpstream() {
        client.mutateWith(jwt(user(), "accounts:read")).get().uri("/api/v1/accounts/NL91ABNA0417164300")
                .header("Cookie", "session=secret").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.cookie").isEqualTo("");
    }

    @Test
    void internalLedgerSettlementEndpointIsNotExposedEvenWithEveryScope() {
        client.mutateWith(jwt(user(), "accounts:read", "accounts:write", "payments:read", "payments:write"))
                .post().uri("/api/v1/transfers")
                .contentType(MediaType.APPLICATION_JSON).bodyValue("{}").exchange()
                .expectStatus().isForbidden();
    }

    @Test
    void livenessProbeIsOpenWithoutToken() {
        client.get().uri("/actuator/health/liveness").exchange().expectStatus().isOk();
    }

    @Test
    void prometheusEndpointRequiresTheOpsRole() {
        client.get().uri("/actuator/prometheus").exchange().expectStatus().isUnauthorized();
        client.mutateWith(jwt(user(), "accounts:read")).get().uri("/actuator/prometheus").exchange()
                .expectStatus().isForbidden();
    }
}
