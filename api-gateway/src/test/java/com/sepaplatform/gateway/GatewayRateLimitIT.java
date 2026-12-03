package com.sepaplatform.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(properties = {
        "gateway.rate-limit.payments.replenish-rate=1",
        "gateway.rate-limit.payments.burst-capacity=3"
})
@AutoConfigureWebTestClient
@Disabled
class GatewayRateLimitIT extends AbstractGatewayIT {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        redisProperties(registry);
        registry.add("gateway.upstream.ledger-url", AbstractGatewayIT::upstreamUrl);
        registry.add("gateway.upstream.payments-url", AbstractGatewayIT::upstreamUrl);
    }

    @Autowired WebTestClient client;

    @Test
    @Disabled
    void burstBeyondTheBucketIsThrottledWith429AndRateLimitHeaders() {
        String subject = "user-" + UUID.randomUUID();
        List<Integer> statuses = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            statuses.add(client.mutateWith(jwt(subject, "payments:read")).get()
                    .uri("/api/v1/payments/" + UUID.randomUUID()).exchange()
                    .expectHeader().valueEquals("X-RateLimit-Replenish-Rate", "1")
                    .returnResult(String.class).getStatus().value());
        }
        assertThat(statuses.get(0)).isEqualTo(200);
        assertThat(statuses).contains(429);
    }

    @Test
    @Disabled
    void eachCallerHasItsOwnBucket() {
        String noisy = "noisy-" + UUID.randomUUID();
        for (int i = 0; i < 10; i++) {
            client.mutateWith(jwt(noisy, "payments:read")).get().uri("/api/v1/payments/" + UUID.randomUUID())
                    .exchange().returnResult(String.class);
        }
        client.mutateWith(jwt("quiet-" + UUID.randomUUID(), "payments:read")).get()
                .uri("/api/v1/payments/" + UUID.randomUUID()).exchange()
                .expectStatus().isOk();
    }
}
