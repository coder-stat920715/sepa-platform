package com.sepaplatform.fraud.service;

import com.sepaplatform.common.events.EventTypes;
import com.sepaplatform.common.events.PaymentApprovedEvent;
import com.sepaplatform.common.events.PaymentInitiatedEvent;
import com.sepaplatform.common.events.PaymentRejectedEvent;
import com.sepaplatform.common.events.Topics;
import com.sepaplatform.common.outbox.OutboxService;
import com.sepaplatform.fraud.domain.ScreeningDecision;
import com.sepaplatform.fraud.repository.ScreeningDecisionRepository;
import com.sepaplatform.fraud.rules.FraudScreeningEngine;
import com.sepaplatform.fraud.rules.ScreeningResult;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consumes PaymentInitiated and emits exactly one decision per payment.
 * Decision row + outbox row commit atomically, so a decision is never lost between "decided" and "published".
 * The decision table's primary key is the dedupe guard for at-least-once delivery.
 */
@Service
public class FraudScreeningService {

    private static final Logger log = LoggerFactory.getLogger(FraudScreeningService.class);

    private final FraudScreeningEngine engine;
    private final ScreeningDecisionRepository decisions;
    private final OutboxService outbox;
    private final MeterRegistry metrics;

    public FraudScreeningService(FraudScreeningEngine engine, ScreeningDecisionRepository decisions,
                                 OutboxService outbox, MeterRegistry metrics) {
        this.engine = engine;
        this.decisions = decisions;
        this.outbox = outbox;
        this.metrics = metrics;
    }

    @Transactional
    public void screen(PaymentInitiatedEvent payment) {
        UUID paymentId = payment.paymentId();
        if (decisions.existsById(paymentId)) {
            log.info("Payment {} already screened, ignoring duplicate delivery", paymentId);
            return;
        }

        ScreeningResult result = engine.screen(payment);
        UUID eventId = UUID.randomUUID();
        if (result.approved()) {
            decisions.save(ScreeningDecision.approved(paymentId));
            outbox.enqueue(eventId, paymentId, Topics.PAYMENT_DECISIONS, EventTypes.PAYMENT_APPROVED,
                    new PaymentApprovedEvent(eventId, paymentId, Instant.now()));
            log.info("Payment {} approved", paymentId);
        } else {
            decisions.save(ScreeningDecision.rejected(paymentId, result.reasonCodes(), result.reasonDetail()));
            outbox.enqueue(eventId, paymentId, Topics.PAYMENT_DECISIONS, EventTypes.PAYMENT_REJECTED,
                    new PaymentRejectedEvent(eventId, paymentId, result.reasonCodes(), result.reasonDetail(),
                            Instant.now()));
            log.warn("Payment {} rejected: {}", paymentId, result.reasonCodes());
        }
        metrics.counter("fraud.decisions", "decision", result.approved() ? "APPROVED" : "REJECTED").increment();
    }
}
