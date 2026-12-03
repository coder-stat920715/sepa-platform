package com.sepaplatform.fraud.config;

import java.math.BigDecimal;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("fraud.rules")
public record FraudProperties(
        @DefaultValue("10000.00") BigDecimal highValueThreshold,
        @DefaultValue("5") int velocityMaxPayments,
        @DefaultValue("60s") Duration velocityWindow) {
}
