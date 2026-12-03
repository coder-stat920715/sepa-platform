package com.sepaplatform.gateway.config;

import com.sepaplatform.gateway.web.SecurityProblemHandlers;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatchers;
import reactor.core.publisher.Flux;

/**
 * Zero-trust edge: stateless bearer tokens, scope-based authorisation, deny by default.
 * Scopes (Entra ID "scp" claim) become SCOPE_* authorities; app roles (the "roles" claim) become ROLE_*.
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Bean
    SecurityWebFilterChain apiSecurity(ServerHttpSecurity http, SecurityProblemHandlers problems) {
        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)               // no cookies/sessions: CSRF does not apply
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(problems.entryPoint())
                        .accessDeniedHandler(problems.accessDenied()))
                .authorizeExchange(ex -> ex
                        .pathMatchers("/actuator/health/**", "/actuator/info").permitAll()
                        .pathMatchers("/fallback/**").permitAll()
                        .pathMatchers("/actuator/**").hasRole("OPS")
                        .pathMatchers(HttpMethod.POST, "/api/v1/payments").hasAuthority("SCOPE_payments:write")
                        .pathMatchers(HttpMethod.GET, "/api/v1/payments/**").hasAuthority("SCOPE_payments:read")
                        .pathMatchers(HttpMethod.GET, "/api/v1/accounts/**").hasAuthority("SCOPE_accounts:read")
                        .pathMatchers("/api/v1/accounts/**").hasAuthority("SCOPE_accounts:write")
                        .anyExchange().denyAll())                          // everything not listed, e.g. /api/v1/transfers
                .oauth2ResourceServer(oauth -> oauth
                        .authenticationEntryPoint(problems.entryPoint())
                        .accessDeniedHandler(problems.accessDenied())
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())))
                .build();
    }

    /** Developer-machine only: lets GET /dev/token be called without a token. */
    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    @Profile("local")
    SecurityWebFilterChain devTokenSecurity(ServerHttpSecurity http) {
        return http
                .securityMatcher(ServerWebExchangeMatchers.pathMatchers("/dev/**"))
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(ex -> ex.anyExchange().permitAll())
                .build();
    }

    @Bean
    ReactiveJwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter scopes = new JwtGrantedAuthoritiesConverter(); // reads "scope" and "scp"
        ReactiveJwtAuthenticationConverter converter = new ReactiveJwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            Collection<GrantedAuthority> authorities = new ArrayList<>(scopes.convert(jwt));
            List<String> roles = jwt.getClaimAsStringList("roles");
            if (roles != null) {
                roles.forEach(role -> authorities.add(new SimpleGrantedAuthority("ROLE_" + role)));
            }
            return Flux.fromIterable(authorities);
        });
        return converter;
    }
}
