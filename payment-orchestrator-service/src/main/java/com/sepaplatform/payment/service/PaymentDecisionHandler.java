package com.sepaplatform.payment.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sepaplatform.common.events.EventTypes;
import com.sepaplatform.common.events.PaymentApprovedEvent;
import com.sepaplatform.common.events.PaymentRejectedEvent;
import com.sepaplatform.common.messaging.IncomingMessage;
import com.sepaplatform.common.messaging.NonRetryableMessageException;
import org.springframework.stereotype.Component;

/** Dispatches payment-decisions messages by subject. Malformed messages are dead-lettered, not retried. */
@Component
public class PaymentDecisionHandler {

    private final ObjectMapper objectMapper;
    private final PaymentSagaService saga;

    public PaymentDecisionHandler(ObjectMapper objectMapper, PaymentSagaService saga) {
        this.objectMapper = objectMapper;
        this.saga = saga;
    }

    public void handle(IncomingMessage message) {
        String type = message.eventType();
        try {
            if (EventTypes.PAYMENT_APPROVED.equals(type)) {
                saga.onApproved(objectMapper.readValue(message.body(), PaymentApprovedEvent.class));
            } else if (EventTypes.PAYMENT_REJECTED.equals(type)) {
                saga.onRejected(objectMapper.readValue(message.body(), PaymentRejectedEvent.class));
            } else {
                throw new NonRetryableMessageException("Unknown event type: " + type);
            }
        } catch (JsonProcessingException e) {
            throw new NonRetryableMessageException("Malformed " + type + " payload", e);
        }
    }
}
