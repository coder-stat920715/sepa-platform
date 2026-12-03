package com.sepaplatform.common.messaging;

import com.azure.identity.DefaultAzureCredentialBuilder;
import com.azure.messaging.servicebus.ServiceBusClientBuilder;
import com.azure.messaging.servicebus.ServiceBusErrorContext;
import com.azure.messaging.servicebus.ServiceBusProcessorClient;
import com.azure.messaging.servicebus.ServiceBusReceivedMessageContext;
import com.azure.messaging.servicebus.ServiceBusSenderClient;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.util.StringUtils;

/** Builds and caches Service Bus senders and builds processors, for connection-string or managed-identity auth. */
public class ServiceBusClientFactory implements DisposableBean {

    private final ServiceBusProperties properties;
    private final Map<String, ServiceBusSenderClient> senders = new ConcurrentHashMap<>();

    public ServiceBusClientFactory(ServiceBusProperties properties) {
        this.properties = properties;
    }

    public ServiceBusSenderClient sender(String topic) {
        return senders.computeIfAbsent(topic, t -> newBuilder().sender().topicName(t).buildClient());
    }

    public ServiceBusProcessorClient processor(String topic, String subscription, int maxConcurrentCalls,
                                               Consumer<ServiceBusReceivedMessageContext> onMessage,
                                               Consumer<ServiceBusErrorContext> onError) {
        return newBuilder().processor()
                .topicName(topic)
                .subscriptionName(subscription)
                .maxConcurrentCalls(maxConcurrentCalls)
                .disableAutoComplete()
                .processMessage(onMessage)
                .processError(onError)
                .buildProcessorClient();
    }

    private ServiceBusClientBuilder newBuilder() {
        ServiceBusClientBuilder builder = new ServiceBusClientBuilder();
        if (StringUtils.hasText(properties.connectionString())) {
            return builder.connectionString(properties.connectionString());
        }
        if (StringUtils.hasText(properties.fullyQualifiedNamespace())) {
            return builder.fullyQualifiedNamespace(properties.fullyQualifiedNamespace())
                    .credential(new DefaultAzureCredentialBuilder().build());
        }
        throw new IllegalStateException(
                "Set sepa.messaging.service-bus.connection-string or sepa.messaging.service-bus.fully-qualified-namespace");
    }

    @Override
    public void destroy() {
        senders.values().forEach(ServiceBusSenderClient::close);
        senders.clear();
    }
}
