package com.sepaplatform.fraud.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sepaplatform.common.events.EventTypes;
import com.sepaplatform.common.events.PaymentInitiatedEvent;
import com.sepaplatform.common.messaging.IncomingMessage;
import com.sepaplatform.common.messaging.NonRetryableMessageException;
import org.springframework.stereotype.Component;

@Component
public class PaymentInitiatedHandler {

    private final ObjectMapper objectMapper;
    private final FraudScreeningService screeningService;

    public PaymentInitiatedHandler(ObjectMapper objectMapper, FraudScreeningService screeningService) {
        this.objectMapper = objectMapper;
        this.screeningService = screeningService;
    }

    public void handle(IncomingMessage message) {
        if (!EventTypes.PAYMENT_INITIATED.equals(message.eventType())) {
            throw new NonRetryableMessageException("Unexpected event type: " + message.eventType());
        }
        try {
            screeningService.screen(objectMapper.readValue(message.body(), PaymentInitiatedEvent.class));
        } catch (JsonProcessingException e) {
            throw new NonRetryableMessageException("Malformed PaymentInitiatedEvent payload", e);
        }
    }
}
