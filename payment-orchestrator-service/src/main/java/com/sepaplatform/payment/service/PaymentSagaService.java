package com.sepaplatform.payment.service;

import com.sepaplatform.common.events.PaymentApprovedEvent;
import com.sepaplatform.common.events.PaymentRejectedEvent;
import com.sepaplatform.payment.domain.Payment;
import com.sepaplatform.payment.domain.PaymentStatus;
import com.sepaplatform.payment.ledger.LedgerClient;
import com.sepaplatform.payment.repository.PaymentRepository;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Reacts to fraud decisions (Saga, choreography over Service Bus; the orchestrator owns the money-moving step).
 *
 * <pre>
 *   PENDING --Approved--> ledger.settle --ok--------> COMPLETED
 *                                       --rejected--> FAILED        (nothing to undo: settlement is atomic)
 *                                       --down------> exception -> redelivery
 *   PENDING   --Rejected--> REJECTED                                (nothing moved yet)
 *   COMPLETED --Rejected--> ledger.reverse -> REVERSED              (compensating transaction)
 * </pre>
 *
 * Every step is idempotent: events can arrive twice or out of order. Deliberately not @Transactional: no database
 * transaction is held open across the HTTP call to the ledger. Concurrent updates are caught by @Version, after which
 * the broker redelivers and the second attempt sees the final state and does nothing.
 */
@Service
public class PaymentSagaService {

    private static final Logger log = LoggerFactory.getLogger(PaymentSagaService.class);

    private final PaymentRepository payments;
    private final LedgerClient ledger;

    public PaymentSagaService(PaymentRepository payments, LedgerClient ledger) {
        this.payments = payments;
        this.ledger = ledger;
    }

    public void onApproved(PaymentApprovedEvent event) {
        Optional<Payment> found = payments.findById(event.paymentId());
        if (found.isEmpty()) {
            log.warn("Approval for unknown payment {} ignored", event.paymentId());
            return;
        }
        Payment payment = found.get();
        if (payment.getStatus() != PaymentStatus.PENDING) {
            log.info("Approval for payment {} ignored: already {}", payment.getId(), payment.getStatus());
            return;
        }
        try {
            ledger.settle(payment);
            payment.markCompleted();
            log.info("Payment {} completed", payment.getId());
        } catch (LedgerClient.Rejected rejected) {
            payment.markFailed(rejected.code());
            log.warn("Payment {} failed: ledger answered {}", payment.getId(), rejected.code());
        }
        // LedgerClient.Unavailable propagates on purpose: the message is abandoned and redelivered.
        payments.save(payment);
    }

    public void onRejected(PaymentRejectedEvent event) {
        Optional<Payment> found = payments.findById(event.paymentId());
        if (found.isEmpty()) {
            log.warn("Rejection for unknown payment {} ignored", event.paymentId());
            return;
        }
        Payment payment = found.get();
        switch (payment.getStatus()) {
            case PENDING -> {
                payment.markRejected(event.reasonCodes());
                payments.save(payment);
                log.info("Payment {} rejected by fraud screening: {}", payment.getId(), event.reasonCodes());
            }
            case COMPLETED -> {
                ledger.reverse(payment.getId());
                payment.markReversed(event.reasonCodes());
                payments.save(payment);
                log.warn("Payment {} was already settled; compensated by ledger reversal ({})", payment.getId(),
                        event.reasonCodes());
            }
            default -> log.info("Rejection for payment {} ignored: already {}", payment.getId(),
                    payment.getStatus());
        }
    }
}
