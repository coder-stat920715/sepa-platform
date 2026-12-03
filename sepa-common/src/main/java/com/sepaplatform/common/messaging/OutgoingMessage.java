package com.sepaplatform.common.messaging;

/** Broker-neutral message handed to an {@link EventPublisher}. messageId enables broker-side deduplication. */
public record OutgoingMessage(String topic, String messageId, String eventType, String correlationId, String payload) {
}
