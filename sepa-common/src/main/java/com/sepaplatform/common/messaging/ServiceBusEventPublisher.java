package com.sepaplatform.common.messaging;

import com.azure.messaging.servicebus.ServiceBusMessage;
import org.springframework.util.StringUtils;

public class ServiceBusEventPublisher implements EventPublisher {

    private final ServiceBusClientFactory factory;

    public ServiceBusEventPublisher(ServiceBusClientFactory factory) {
        this.factory = factory;
    }

    @Override
    public void publish(OutgoingMessage out) {
        ServiceBusMessage message = new ServiceBusMessage(out.payload());
        message.setMessageId(out.messageId());
        message.setContentType("application/json");
        message.setSubject(out.eventType());
        if (StringUtils.hasText(out.correlationId())) {
            message.setCorrelationId(out.correlationId());
        }
        factory.sender(out.topic()).sendMessage(message);
    }
}
