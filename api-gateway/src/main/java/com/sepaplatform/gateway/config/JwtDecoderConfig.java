package com.sepaplatform.gateway.config;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;

/** Production decoder (Entra ID JWKS, fetched lazily and cached) and a local HS256 decoder for development. */
@Configuration
public class JwtDecoderConfig {

    @Bean
    @Profile("!local")
    ReactiveJwtDecoder jwtDecoder(SecurityProperties properties) {
        NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder.withJwkSetUri(properties.jwkSetUri()).build();
        decoder.setJwtValidator(JwtValidation.validator(properties));
        return decoder;
    }

    @Configuration
    @Profile("local")
    static class LocalJwt {

        @Bean
        ReactiveJwtDecoder localJwtDecoder(SecurityProperties properties) {
            byte[] secret = properties.localSecret().getBytes(StandardCharsets.UTF_8);
            NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder
                    .withSecretKey(new SecretKeySpec(secret, "HmacSHA256"))
                    .macAlgorithm(MacAlgorithm.HS256)
                    .build();
            decoder.setJwtValidator(JwtValidation.validator(properties));
            return decoder;
        }

        @Bean
        JwtEncoder localJwtEncoder(SecurityProperties properties) {
            return new NimbusJwtEncoder(new ImmutableSecret<>(properties.localSecret().getBytes(StandardCharsets.UTF_8)));
        }
    }
}
