package com.sepaplatform.gateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("gateway.security")
public record SecurityProperties(
        @DefaultValue("http://localhost:9999/jwks") String jwkSetUri,
        @DefaultValue("") String issuer,
        @DefaultValue("api://sepa-platform") String audience,
        @DefaultValue("local-dev-secret-change-me-32-bytes-min!") String localSecret) {
}
