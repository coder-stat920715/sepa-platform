package com.sepaplatform.common.events;

import java.time.Instant;
import java.util.UUID;

/** Fraud screening passed: the orchestrator may settle on the ledger. */
public record PaymentApprovedEvent(UUID eventId, UUID paymentId, Instant occurredAt) {
}
