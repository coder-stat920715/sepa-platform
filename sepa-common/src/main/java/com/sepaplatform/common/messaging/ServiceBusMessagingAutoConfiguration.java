package com.sepaplatform.common.messaging;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/** Active unless sepa.messaging.service-bus.enabled=false (tests replace the publisher with an in-memory one). */
@AutoConfiguration
@EnableConfigurationProperties(ServiceBusProperties.class)
@ConditionalOnProperty(prefix = "sepa.messaging.service-bus", name = "enabled", havingValue = "true",
        matchIfMissing = true)
public class ServiceBusMessagingAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    ServiceBusClientFactory serviceBusClientFactory(ServiceBusProperties properties) {
        return new ServiceBusClientFactory(properties);
    }

    @Bean
    @ConditionalOnMissingBean(EventPublisher.class)
    EventPublisher serviceBusEventPublisher(ServiceBusClientFactory factory) {
        return new ServiceBusEventPublisher(factory);
    }
}
