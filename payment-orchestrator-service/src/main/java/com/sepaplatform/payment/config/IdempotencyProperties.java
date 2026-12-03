package com.sepaplatform.payment.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("sepa.idempotency")
public record IdempotencyProperties(
        @DefaultValue("30s") Duration inProgressTtl,
        @DefaultValue("24h") Duration completedTtl) {
}
