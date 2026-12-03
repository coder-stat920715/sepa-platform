package com.sepaplatform.common.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Published by the orchestrator once a payment is durably accepted. */
public record PaymentInitiatedEvent(
        UUID eventId,
        UUID paymentId,
        String debtorIban,
        String creditorIban,
        BigDecimal amount,
        String currency,
        String reference,
        Instant occurredAt) {
}
