package com.sepaplatform.payment;

import com.sepaplatform.common.messaging.InMemoryEventPublisher;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Real PostgreSQL + Redis (singleton containers, started once per JVM). Service Bus is switched off and replaced
 * by an in-memory publisher, so the outbox relay is exercised end to end without a broker.
 */
@SpringBootTest(properties = {
        "sepa.messaging.service-bus.enabled=false",
        "sepa.outbox.poll-interval-ms=200"
})
@AutoConfigureMockMvc
@Import(AbstractIntegrationIT.TestMessagingConfig.class)
abstract class AbstractIntegrationIT {

    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    static {
        try {
            POSTGRES.start();
            REDIS.start();
        } catch (RuntimeException e) {
            throw new IllegalStateException(
                    "Testcontainers could not start PostgreSQL/Redis. Check that Docker is running (run: docker ps). "
                            + "Docker Engine 29+ needs -Dapi.version=1.44 (set by this build; override with -Ddocker.api.version=...). "
                            + "The root cause is in the \"Caused by\" section below.", e);
        }
    }

    @DynamicPropertySource
    static void infrastructure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @TestConfiguration
    static class TestMessagingConfig {
        @Bean
        InMemoryEventPublisher inMemoryEventPublisher() {
            return new InMemoryEventPublisher();
        }
    }
}
