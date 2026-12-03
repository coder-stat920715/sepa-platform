package com.sepaplatform.fraud;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.sepaplatform.common.events.EventTypes;
import com.sepaplatform.common.events.PaymentInitiatedEvent;
import com.sepaplatform.common.events.Topics;
import com.sepaplatform.common.messaging.InMemoryEventPublisher;
import com.sepaplatform.common.messaging.OutgoingMessage;
import com.sepaplatform.fraud.domain.Decision;
import com.sepaplatform.fraud.domain.SanctionedIban;
import com.sepaplatform.fraud.repository.SanctionedIbanRepository;
import com.sepaplatform.fraud.repository.ScreeningDecisionRepository;
import com.sepaplatform.fraud.service.FraudScreeningService;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;

/** Real PostgreSQL + Redis; the broker is replaced by an in-memory publisher so the outbox relay is exercised. */
@SpringBootTest(properties = {
        "sepa.messaging.service-bus.enabled=false",
        "sepa.outbox.poll-interval-ms=200"
})
@Import(FraudScreeningIT.TestMessagingConfig.class)
@Disabled
class FraudScreeningIT {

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

    @Autowired FraudScreeningService service;
    @Autowired ScreeningDecisionRepository decisions;
    @Autowired SanctionedIbanRepository sanctions;
    @Autowired InMemoryEventPublisher publisher;

    private static String freshIban() {
        return "NL91ABNA" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private static PaymentInitiatedEvent payment(String debtor, String creditor, String amount) {
        return new PaymentInitiatedEvent(UUID.randomUUID(), UUID.randomUUID(), debtor, creditor,
                new BigDecimal(amount), "EUR", "ref", Instant.now());
    }

    private List<OutgoingMessage> messagesFor(UUID paymentId) {
        return publisher.messages().stream().filter(m -> m.payload().contains(paymentId.toString())).toList();
    }

    @Test
    void cleanPaymentIsApprovedAndPublishedToTheDecisionsTopic() {
        PaymentInitiatedEvent event = payment(freshIban(), freshIban(), "250.00");

        service.screen(event);

        assertThat(decisions.findById(event.paymentId()).orElseThrow().getDecision()).isEqualTo(Decision.APPROVED);
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            List<OutgoingMessage> sent = messagesFor(event.paymentId());
            assertThat(sent).hasSize(1);
            assertThat(sent.get(0).topic()).isEqualTo(Topics.PAYMENT_DECISIONS);
            assertThat(sent.get(0).eventType()).isEqualTo(EventTypes.PAYMENT_APPROVED);
        });
    }

    @Test
    void highValuePaymentIsRejected() {
        PaymentInitiatedEvent event = payment(freshIban(), freshIban(), "10000.01");

        service.screen(event);

        var decision = decisions.findById(event.paymentId()).orElseThrow();
        assertThat(decision.getDecision()).isEqualTo(Decision.REJECTED);
        assertThat(decision.getReasonCodes()).isEqualTo("HIGH_VALUE");
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(messagesFor(event.paymentId())).extracting(OutgoingMessage::eventType)
                        .containsExactly(EventTypes.PAYMENT_REJECTED));
    }

    @Test
    void paymentToSanctionedIbanIsRejected() {
        String sanctioned = freshIban();
        sanctions.save(new SanctionedIban(sanctioned, "test"));
        PaymentInitiatedEvent event = payment(freshIban(), sanctioned, "10.00");

        service.screen(event);

        var decision = decisions.findById(event.paymentId()).orElseThrow();
        assertThat(decision.getDecision()).isEqualTo(Decision.REJECTED);
        assertThat(decision.getReasonCodes()).isEqualTo("SANCTIONED_IBAN");
    }

    @Test
    void sixthPaymentFromTheSameDebtorWithinTheWindowIsRejectedForVelocity() {
        String debtor = freshIban();
        String creditor = freshIban();
        for (int i = 1; i <= 5; i++) {
            PaymentInitiatedEvent event = payment(debtor, creditor, "1.00");
            service.screen(event);
            assertThat(decisions.findById(event.paymentId()).orElseThrow().getDecision())
                    .as("payment %d", i).isEqualTo(Decision.APPROVED);
        }

        PaymentInitiatedEvent sixth = payment(debtor, creditor, "1.00");
        service.screen(sixth);

        var decision = decisions.findById(sixth.paymentId()).orElseThrow();
        assertThat(decision.getDecision()).isEqualTo(Decision.REJECTED);
        assertThat(decision.getReasonCodes()).isEqualTo("VELOCITY");
    }

    @Test
    void duplicateDeliveryPublishesExactlyOneDecision() throws Exception {
        PaymentInitiatedEvent event = payment(freshIban(), freshIban(), "75.00");

        service.screen(event);
        service.screen(event);
        service.screen(event);

        await().atMost(Duration.ofSeconds(10)).until(() -> messagesFor(event.paymentId()).size() == 1);
        Thread.sleep(600);
        assertThat(messagesFor(event.paymentId())).hasSize(1);
    }
}
