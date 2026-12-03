package com.sepaplatform.payment.service;

import com.sepaplatform.common.events.EventTypes;
import com.sepaplatform.common.events.PaymentInitiatedEvent;
import com.sepaplatform.common.events.Topics;
import com.sepaplatform.common.iban.Ibans;
import com.sepaplatform.common.outbox.OutboxService;
import com.sepaplatform.payment.domain.Payment;
import com.sepaplatform.payment.repository.PaymentRepository;
import com.sepaplatform.payment.web.PaymentDtos.InitiatePaymentRequest;
import com.sepaplatform.payment.web.PaymentDtos.PaymentResponse;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Accepts a payment. In ONE database transaction it inserts the payment and the PaymentInitiatedEvent outbox row, so
 * the event exists if and only if the payment exists. Publishing to Service Bus happens later in the OutboxRelay.
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private static final Pattern IDEMPOTENCY_KEY = Pattern.compile("^[A-Za-z0-9._-]{1,64}$");

    public record PaymentResult(PaymentResponse response, boolean replayed) {
    }

    private final PaymentRepository payments;
    private final OutboxService outbox;
    private final IdempotencyStore idempotency;
    private final TransactionTemplate tx;

    public PaymentService(PaymentRepository payments, OutboxService outbox, IdempotencyStore idempotency,
                          PlatformTransactionManager transactionManager) {
        this.payments = payments;
        this.outbox = outbox;
        this.idempotency = idempotency;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public PaymentResult initiate(String idempotencyKey, InitiatePaymentRequest request) {
        if (idempotencyKey == null || !IDEMPOTENCY_KEY.matcher(idempotencyKey).matches()) {
            throw new PaymentException.InvalidPayment(
                    "Header Idempotency-Key is required (1-64 chars: letters, digits, '.', '_', '-')");
        }
        String debtor = Ibans.normalize(request.debtorIban());
        String creditor = Ibans.normalize(request.creditorIban());
        if (debtor.equals(creditor)) {
            throw new PaymentException.InvalidPayment("Debtor and creditor accounts must differ");
        }
        String hash = requestHash(debtor, creditor, request);

        return switch (idempotency.reserve(idempotencyKey, hash)) {
            case Reservation.Replay replay -> new PaymentResult(replay.response(), true);
            case Reservation.InProgress inProgress -> throw new PaymentException.RequestInProgress();
            case Reservation.Mismatch mismatch -> throw new PaymentException.IdempotencyKeyReused();
            case Reservation.Acquired acquired -> create(idempotencyKey, hash, debtor, creditor, request);
        };
    }

    public PaymentResponse get(UUID paymentId) {
        return payments.findById(paymentId)
                .map(PaymentResponse::from)
                .orElseThrow(() -> new PaymentException.PaymentNotFound(paymentId));
    }

    private PaymentResult create(String key, String hash, String debtor, String creditor,
                                 InitiatePaymentRequest request) {
        try {
            PaymentResponse response = tx.execute(status -> persist(key, debtor, creditor, request));
            idempotency.complete(key, hash, response);
            return new PaymentResult(response, false);
        } catch (DataIntegrityViolationException duplicate) {
            // Redis had lost the key but PostgreSQL still knows it: the UNIQUE constraint saved us.
            Payment existing = payments.findByIdempotencyKey(key).orElseThrow(() -> duplicate);
            if (!sameDetails(existing, debtor, creditor, request.amount())) {
                idempotency.release(key);
                throw new PaymentException.IdempotencyKeyReused();
            }
            log.info("Idempotency key matched an existing payment via the database constraint");
            PaymentResponse response = PaymentResponse.from(existing);
            idempotency.complete(key, hash, response);
            return new PaymentResult(response, true);
        } catch (RuntimeException e) {
            idempotency.release(key);
            throw e;
        }
    }

    private PaymentResponse persist(String key, String debtor, String creditor, InitiatePaymentRequest request) {
        Payment payment = payments.saveAndFlush(Payment.initiate(key, debtor, creditor, request.amount(),
                request.currency(), request.reference()));
        UUID eventId = UUID.randomUUID();
        outbox.enqueue(eventId, payment.getId(), Topics.PAYMENT_INITIATED, EventTypes.PAYMENT_INITIATED,
                new PaymentInitiatedEvent(eventId, payment.getId(), debtor, creditor, request.amount(),
                        request.currency(), request.reference(), Instant.now()));
        log.info("Accepted payment {} ({} {}) {} -> {}", payment.getId(), request.amount(), request.currency(),
                Ibans.mask(debtor), Ibans.mask(creditor));
        return PaymentResponse.from(payment);
    }

    private static boolean sameDetails(Payment p, String debtor, String creditor, BigDecimal amount) {
        return p.getDebtorIban().equals(debtor) && p.getCreditorIban().equals(creditor)
                && p.getAmount().compareTo(amount) == 0;
    }

    private static String requestHash(String debtor, String creditor, InitiatePaymentRequest request) {
        String canonical = String.join("|", debtor, creditor, request.amount().stripTrailingZeros().toPlainString(),
                request.currency(), request.reference() == null ? "" : request.reference());
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }
}
