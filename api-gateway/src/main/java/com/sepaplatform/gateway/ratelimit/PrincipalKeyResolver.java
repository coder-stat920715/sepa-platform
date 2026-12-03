package com.sepaplatform.gateway.ratelimit;

import java.net.InetSocketAddress;
import java.security.Principal;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Rate-limit bucket per authenticated caller (the token's subject), so one noisy client cannot starve the others.
 * The Redis token-bucket (Lua script) is shared by all gateway replicas. If Redis is unreachable the limiter fails
 * open: availability of payments wins over throttling, and the circuit breaker plus downstream idempotency still protect
 * the system.
 */
@Component("principalKeyResolver")
public class PrincipalKeyResolver implements KeyResolver {

    @Override
    public Mono<String> resolve(ServerWebExchange exchange) {
        return exchange.<Principal>getPrincipal()
                .map(Principal::getName)
                .switchIfEmpty(Mono.fromSupplier(() -> remoteAddress(exchange)));
    }

    private static String remoteAddress(ServerWebExchange exchange) {
        InetSocketAddress address = exchange.getRequest().getRemoteAddress();
        return address == null ? "anonymous" : address.getAddress().getHostAddress();
    }
}
