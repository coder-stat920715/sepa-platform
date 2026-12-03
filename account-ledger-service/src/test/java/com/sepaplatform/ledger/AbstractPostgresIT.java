package com.sepaplatform.ledger;

import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Singleton PostgreSQL container shared by every integration test in the JVM. It is started once in a static
 * initialiser (not per class), so Spring's cached application contexts never point at a stopped container.
 * Flyway runs the real migrations against it, exactly as in production.
 */
@SpringBootTest
@AutoConfigureMockMvc
abstract class AbstractPostgresIT {

    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static {
        try {
            POSTGRES.start();
        } catch (RuntimeException e) {
            throw new IllegalStateException(
                    "Testcontainers could not start PostgreSQL. Check that Docker is running (run: docker ps). "
                            + "Docker Engine 29+ needs -Dapi.version=1.44 (set by this build; override with -Ddocker.api.version=...). "
                            + "The root cause is in the \"Caused by\" section below.", e);
        }
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }
}
