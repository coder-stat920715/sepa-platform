package com.sepaplatform.fraud.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sepaplatform.common.events.EventTypes;
import com.sepaplatform.common.events.PaymentRejectedEvent;
import com.sepaplatform.common.events.Topics;
import com.sepaplatform.common.events.PaymentInitiatedEvent;
import com.sepaplatform.common.outbox.OutboxService;
import com.sepaplatform.fraud.config.FraudProperties;
import com.sepaplatform.fraud.domain.Decision;
import com.sepaplatform.fraud.domain.ScreeningDecision;
import com.sepaplatform.fraud.repository.ScreeningDecisionRepository;
import com.sepaplatform.fraud.rules.FraudScreeningEngine;
import com.sepaplatform.fraud.rules.HighValueRule;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FraudScreeningServiceTest {

    private static final UUID PAYMENT_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");

    @Mock ScreeningDecisionRepository decisions;
    @Mock OutboxService outbox;

    private FraudScreeningService service;

    @BeforeEach
    void setUp() {
        FraudProperties props = new FraudProperties(new BigDecimal("10000.00"), 5, Duration.ofSeconds(60));
        service = new FraudScreeningService(new FraudScreeningEngine(List.of(new HighValueRule(props))), decisions,
                outbox, new SimpleMeterRegistry());
    }

    private static PaymentInitiatedEvent payment(String amount) {
        return new PaymentInitiatedEvent(UUID.randomUUID(), PAYMENT_ID, "NL91ABNA0417164300",
                "DE89370400440532013000", new BigDecimal(amount), "EUR", "ref", Instant.now());
    }

    @Test
    @Disabled
    void cleanPaymentIsApprovedAndAnApprovedEventIsQueued() {
        when(decisions.existsById(PAYMENT_ID)).thenReturn(false);

        service.screen(payment("500.00"));

        ArgumentCaptor<ScreeningDecision> saved = ArgumentCaptor.forClass(ScreeningDecision.class);
        verify(decisions).save(saved.capture());
        assertThat(saved.getValue().getDecision()).isEqualTo(Decision.APPROVED);
        verify(outbox).enqueue(any(UUID.class), eq(PAYMENT_ID), eq(Topics.PAYMENT_DECISIONS),
                eq(EventTypes.PAYMENT_APPROVED), any());
    }

    @Test
    @Disabled
    void highValuePaymentIsRejectedWithReasonCode() {
        when(decisions.existsById(PAYMENT_ID)).thenReturn(false);

        service.screen(payment("10000.01"));

        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(outbox).enqueue(any(UUID.class), eq(PAYMENT_ID), eq(Topics.PAYMENT_DECISIONS),
                eq(EventTypes.PAYMENT_REJECTED), event.capture());
        PaymentRejectedEvent rejected = (PaymentRejectedEvent) event.getValue();
        assertThat(rejected.reasonCodes()).isEqualTo(HighValueRule.CODE);
        assertThat(rejected.paymentId()).isEqualTo(PAYMENT_ID);
    }

    @Test
    @Disabled
    void duplicateDeliveryProducesNoSecondDecision() {
        when(decisions.existsById(PAYMENT_ID)).thenReturn(true);

        service.screen(payment("500.00"));

        verify(decisions, never()).save(any());
        verify(outbox, never()).enqueue(any(), any(), any(), any(), any());
    }
}
