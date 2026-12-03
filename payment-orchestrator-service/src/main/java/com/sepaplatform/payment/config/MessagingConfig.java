package com.sepaplatform.payment.config;

import com.sepaplatform.common.events.Topics;
import com.sepaplatform.common.messaging.ServiceBusClientFactory;
import com.sepaplatform.common.messaging.ServiceBusListener;
import com.sepaplatform.common.messaging.ServiceBusProperties;
import com.sepaplatform.payment.service.PaymentDecisionHandler;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(prefix = "sepa.messaging.service-bus", name = "enabled", havingValue = "true",
        matchIfMissing = true)
public class MessagingConfig {

    @Bean
    ServiceBusListener paymentDecisionListener(ServiceBusClientFactory factory, ServiceBusProperties properties,
                                               PaymentDecisionHandler handler) {
        return new ServiceBusListener(factory, Topics.PAYMENT_DECISIONS, Topics.SUB_PAYMENT_ORCHESTRATOR,
                properties.maxConcurrentCalls(), handler::handle);
    }
}
