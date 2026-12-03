package com.sepaplatform.common.messaging;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Either a connection string (local emulator, or a Key Vault secret) or a fully qualified namespace
 * (for example sepa.servicebus.windows.net) that is authenticated with DefaultAzureCredential / managed identity.
 */
@ConfigurationProperties("sepa.messaging.service-bus")
public record ServiceBusProperties(
        @DefaultValue("true") boolean enabled,
        String connectionString,
        String fullyQualifiedNamespace,
        @DefaultValue("4") int maxConcurrentCalls) {
}
