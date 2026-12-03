package com.sepaplatform.common.messaging;

public record IncomingMessage(String messageId, String eventType, String correlationId, String body,
                              long deliveryCount) {
}
