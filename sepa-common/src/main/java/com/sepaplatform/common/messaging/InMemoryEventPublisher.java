package com.sepaplatform.common.messaging;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Test/local double: records messages instead of sending them. Never registered automatically. */
public class InMemoryEventPublisher implements EventPublisher {

    private final List<OutgoingMessage> messages = new CopyOnWriteArrayList<>();

    @Override
    public void publish(OutgoingMessage message) {
        messages.add(message);
    }

    public List<OutgoingMessage> messages() {
        return List.copyOf(messages);
    }

    public void clear() {
        messages.clear();
    }
}
