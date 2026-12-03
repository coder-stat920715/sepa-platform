package com.sepaplatform.fraud.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.sepaplatform.common.events.PaymentInitiatedEvent;
import com.sepaplatform.fraud.config.FraudProperties;
import com.sepaplatform.fraud.domain.SanctionedIban;
import com.sepaplatform.fraud.repository.SanctionedIbanRepository;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RulesTest {

    private static final String DEBTOR = "NL91ABNA0417164300";
    private static final String CREDITOR = "DE89370400440532013000";
    private static final FraudProperties PROPS =
            new FraudProperties(new BigDecimal("10000.00"), 5, Duration.ofSeconds(60));

    private static PaymentInitiatedEvent payment(String amount) {
        return new PaymentInitiatedEvent(UUID.randomUUID(), UUID.randomUUID(), DEBTOR, CREDITOR,
                new BigDecimal(amount), "EUR", "ref", Instant.now());
    }

    // ---- high value ----

    @Test
    void amountEqualToThresholdIsAllowed() {
        assertThat(new HighValueRule(PROPS).evaluate(payment("10000.00"))).isEmpty();
    }

    @Test
    void amountOneCentAboveThresholdIsRejected() {
        var violation = new HighValueRule(PROPS).evaluate(payment("10000.01"));
        assertThat(violation).isPresent();
        assertThat(violation.get().code()).isEqualTo(HighValueRule.CODE);
    }

    // ---- sanctions ----

    @Test
    void sanctionedCreditorIsRejectedAndTheIbanIsNotEchoed() {
        SanctionedIbanRepository repository = mock(SanctionedIbanRepository.class);
        when(repository.findAllById(List.of(DEBTOR, CREDITOR)))
                .thenReturn(List.of(new SanctionedIban(CREDITOR, "listed")));

        var violation = new SanctionedIbanRule(repository).evaluate(payment("5.00"));

        assertThat(violation).isPresent();
        assertThat(violation.get().code()).isEqualTo(SanctionedIbanRule.CODE);
        assertThat(violation.get().detail()).contains("creditor").doesNotContain(CREDITOR);
    }

    @Test
    void cleanIbansPassTheSanctionsCheck() {
        SanctionedIbanRepository repository = mock(SanctionedIbanRepository.class);
        when(repository.findAllById(List.of(DEBTOR, CREDITOR))).thenReturn(List.of());
        assertThat(new SanctionedIbanRule(repository).evaluate(payment("5.00"))).isEmpty();
    }

    // ---- velocity (in-memory store, Redis variant is covered by the IT) ----

    static class InMemoryVelocityStore implements VelocityStore {
        private final Map<String, Set<UUID>> seen = new HashMap<>();

        @Override
        public long recordAndCount(String debtorIban, UUID paymentId, Instant now, Duration window) {
            Set<UUID> ids = seen.computeIfAbsent(debtorIban, k -> new HashSet<>());
            ids.add(paymentId);
            return ids.size();
        }
    }

    @Test
    void sixthPaymentInTheWindowIsRejected() {
        VelocityRule rule = new VelocityRule(new InMemoryVelocityStore(), PROPS);
        for (int i = 0; i < 5; i++) {
            assertThat(rule.evaluate(payment("1.00"))).as("payment %d", i + 1).isEmpty();
        }
        var violation = rule.evaluate(payment("1.00"));
        assertThat(violation).isPresent();
        assertThat(violation.get().code()).isEqualTo(VelocityRule.CODE);
    }

    @Test
    void redeliveredPaymentIsNotCountedTwice() {
        VelocityRule rule = new VelocityRule(new InMemoryVelocityStore(), PROPS);
        PaymentInitiatedEvent same = payment("1.00");
        for (int i = 0; i < 10; i++) {
            assertThat(rule.evaluate(same)).isEmpty();
        }
    }

    // ---- engine ----

    @Test
    void engineCollectsEveryViolation() {
        FraudRule alwaysA = p -> java.util.Optional.of(new RuleViolation("A", "a"));
        FraudRule alwaysB = p -> java.util.Optional.of(new RuleViolation("B", "b"));
        FraudRule never = p -> java.util.Optional.empty();

        ScreeningResult result = new FraudScreeningEngine(List.of(alwaysA, never, alwaysB)).screen(payment("1.00"));

        assertThat(result.approved()).isFalse();
        assertThat(result.reasonCodes()).isEqualTo("A,B");
        assertThat(result.reasonDetail()).isEqualTo("a; b");
    }

    @Test
    void engineApprovesWhenNoRuleFires() {
        assertThat(new FraudScreeningEngine(List.of(p -> java.util.Optional.empty())).screen(payment("1.00")).approved())
                .isTrue();
    }
}
