package com.sepaplatform.fraud.config;

import com.sepaplatform.common.events.Topics;
import com.sepaplatform.common.messaging.ServiceBusClientFactory;
import com.sepaplatform.common.messaging.ServiceBusListener;
import com.sepaplatform.common.messaging.ServiceBusProperties;
import com.sepaplatform.fraud.service.PaymentInitiatedHandler;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(prefix = "sepa.messaging.service-bus", name = "enabled", havingValue = "true",
        matchIfMissing = true)
public class MessagingConfig {

    @Bean
    ServiceBusListener paymentInitiatedListener(ServiceBusClientFactory factory, ServiceBusProperties properties,
                                                PaymentInitiatedHandler handler) {
        return new ServiceBusListener(factory, Topics.PAYMENT_INITIATED, Topics.SUB_FRAUD_SCREENING,
                properties.maxConcurrentCalls(), handler::handle);
    }
}
