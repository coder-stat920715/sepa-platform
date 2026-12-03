package com.sepaplatform.common.events;

import java.time.Instant;
import java.util.UUID;

/** Fraud screening failed: triggers saga compensation. reasonCodes is a comma-separated list of rule codes. */
public record PaymentRejectedEvent(UUID eventId, UUID paymentId, String reasonCodes, String reasonDetail,
                                   Instant occurredAt) {
}
