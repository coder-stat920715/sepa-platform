package com.sepaplatform.common.messaging;

import com.azure.messaging.servicebus.ServiceBusErrorContext;
import com.azure.messaging.servicebus.ServiceBusProcessorClient;
import com.azure.messaging.servicebus.ServiceBusReceivedMessage;
import com.azure.messaging.servicebus.ServiceBusReceivedMessageContext;
import com.azure.messaging.servicebus.models.DeadLetterOptions;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.context.SmartLifecycle;

/**
 * Peek-lock subscriber tied to the Spring lifecycle.
 * Handler returns normally -> complete. Throws {@link NonRetryableMessageException} -> dead-letter.
 * Any other exception -> leave unsettled: the lock expires and the broker redelivers with a back-off equal to the lock
 * duration (and dead-letters after MaxDeliveryCount).
 * Delivery is at-least-once, therefore every handler must be idempotent.
 */
public class ServiceBusListener implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(ServiceBusListener.class);

    private final String name;
    private final Consumer<IncomingMessage> handler;
    private final ServiceBusProcessorClient processor;

    public ServiceBusListener(ServiceBusClientFactory factory, String topic, String subscription,
                              int maxConcurrentCalls, Consumer<IncomingMessage> handler) {
        this.name = topic + "/" + subscription;
        this.handler = handler;
        this.processor = factory.processor(topic, subscription, maxConcurrentCalls, this::onMessage, this::onError);
    }

    @Override
    public void start() {
        processor.start();
        log.info("Service Bus listener started: {}", name);
    }

    @Override
    public void stop() {
        processor.close();
        log.info("Service Bus listener stopped: {}", name);
    }

    @Override
    public boolean isRunning() {
        return processor.isRunning();
    }

    private void onMessage(ServiceBusReceivedMessageContext context) {
        ServiceBusReceivedMessage message = context.getMessage();
        String correlationId = message.getCorrelationId();
        if (correlationId != null) {
            MDC.put("correlationId", correlationId);
        }
        try {
            handler.accept(new IncomingMessage(message.getMessageId(), message.getSubject(), correlationId,
                    message.getBody().toString(), message.getDeliveryCount()));
            context.complete();
        } catch (NonRetryableMessageException e) {
            log.error("Dead-lettering message {} from {}: {}", message.getMessageId(), name, e.getMessage());
            context.deadLetter(new DeadLetterOptions()
                    .setDeadLetterReason("NON_RETRYABLE")
                    .setDeadLetterErrorDescription(truncate(e.getMessage())));
        } catch (Exception e) {
            // Deliberately NOT abandoned: abandon makes the broker redeliver immediately, so a short outage of a
            // dependency (ledger, Redis, database) would burn all delivery attempts within seconds and dead-letter a
            // healthy message. Leaving the message unsettled lets the peek-lock expire (LockDuration, 1 minute),
            // which gives a natural back-off: about 10 minutes of retries before the dead-letter queue.
            log.warn("Handler failed for message {} from {} (delivery {}), it will be redelivered when its lock expires: {}",
                    message.getMessageId(), name, message.getDeliveryCount(), e.toString());
        } finally {
            MDC.remove("correlationId");
        }
    }

    private void onError(ServiceBusErrorContext context) {
        log.error("Service Bus error on {} (source {}): {}", name, context.getErrorSource(),
                context.getException().toString());
    }

    private static String truncate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= 500 ? text : text.substring(0, 500);
    }
}
