package com.sepaplatform.common.outbox;

import com.sepaplatform.common.messaging.EventPublisher;
import com.sepaplatform.common.messaging.OutgoingMessage;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Transactional Outbox, read side (polling publisher). Guarantees at-least-once delivery: a row is only marked
 * published after the broker accepted it; if the app crashes in between, the row is sent again. The message id
 * equals the outbox id, so consumers (and Service Bus duplicate detection) can de-duplicate.
 */
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxEventRepository repository;
    private final EventPublisher publisher;
    private final TransactionTemplate tx;
    private final int batchSize;
    private final Duration retention;
    private final Counter publishedCounter;
    private final Counter failedCounter;

    public OutboxRelay(OutboxEventRepository repository, EventPublisher publisher,
                       PlatformTransactionManager transactionManager, MeterRegistry registry,
                       int batchSize, Duration retention) {
        this.repository = repository;
        this.publisher = publisher;
        this.tx = new TransactionTemplate(transactionManager);
        this.batchSize = batchSize;
        this.retention = retention;
        this.publishedCounter = registry.counter("outbox.published");
        this.failedCounter = registry.counter("outbox.publish.failures");
        Gauge.builder("outbox.pending", repository, OutboxEventRepository::countByPublishedAtIsNull)
                .description("Outbox rows not yet published")
                .register(registry);
    }

    @Scheduled(fixedDelayString = "${sepa.outbox.poll-interval-ms:500}")
    public void relay() {
        int published;
        do {
            published = relayBatch();
        } while (published == batchSize);
    }

    /** Publishes one batch inside one transaction; returns how many rows were published. */
    int relayBatch() {
        Integer published = tx.execute(status -> {
            List<OutboxEvent> batch = repository.lockNextBatch(batchSize);
            int ok = 0;
            for (OutboxEvent event : batch) {
                try {
                    publisher.publish(new OutgoingMessage(event.getTopic(), event.getId().toString(),
                            event.getEventType(), event.getCorrelationId(), event.getPayload()));
                    event.markPublished();
                    ok++;
                } catch (RuntimeException e) {
                    event.recordFailure(e.toString());
                    failedCounter.increment();
                    log.warn("Outbox publish failed for {} ({}), attempt {}: {}", event.getId(), event.getEventType(),
                            event.getAttempts(), e.toString());
                    break; // keep ordering: stop this batch, retry on the next poll
                }
            }
            publishedCounter.increment(ok);
            return ok;
        });
        return published == null ? 0 : published;
    }

    @Scheduled(fixedDelayString = "${sepa.outbox.cleanup-interval-ms:3600000}",
            initialDelayString = "${sepa.outbox.cleanup-interval-ms:3600000}")
    public void purgePublished() {
        Integer deleted = tx.execute(status -> repository.deletePublishedBefore(Instant.now().minus(retention)));
        if (deleted != null && deleted > 0) {
            log.info("Purged {} published outbox rows older than {}", deleted, retention);
        }
    }
}
