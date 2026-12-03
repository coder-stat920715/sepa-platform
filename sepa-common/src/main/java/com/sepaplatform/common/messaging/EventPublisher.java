package com.sepaplatform.common.messaging;

public interface EventPublisher {

    /** Blocks until the broker has accepted the message; throws on failure so the outbox keeps the row. */
    void publish(OutgoingMessage message);
}
