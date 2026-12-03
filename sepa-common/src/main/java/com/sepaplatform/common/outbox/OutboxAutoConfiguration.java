package com.sepaplatform.common.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sepaplatform.common.messaging.EventPublisher;
import com.sepaplatform.common.messaging.ServiceBusMessagingAutoConfiguration;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Wires the outbox. The host service must scan the entity and repository package, e.g.
 * {@code @EntityScan} and {@code @EnableJpaRepositories} including com.sepaplatform.common.outbox,
 * and own the outbox_event table through its own Flyway migration.
 */
@AutoConfiguration(after = ServiceBusMessagingAutoConfiguration.class)
@EnableScheduling
@ConditionalOnProperty(prefix = "sepa.outbox", name = "enabled", havingValue = "true", matchIfMissing = true)
public class OutboxAutoConfiguration {

    @Bean
    OutboxService outboxService(OutboxEventRepository repository, ObjectMapper objectMapper) {
        return new OutboxService(repository, objectMapper);
    }

    @Bean
    OutboxRelay outboxRelay(OutboxEventRepository repository, EventPublisher publisher,
                            PlatformTransactionManager transactionManager, MeterRegistry registry,
                            @Value("${sepa.outbox.batch-size:50}") int batchSize,
                            @Value("${sepa.outbox.retention:P7D}") Duration retention) {
        return new OutboxRelay(repository, publisher, transactionManager, registry, batchSize, retention);
    }
}
