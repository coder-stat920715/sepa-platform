package com.sepaplatform.gateway.web;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.security.web.server.ServerAuthenticationEntryPoint;
import org.springframework.security.web.server.authorization.ServerAccessDeniedHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/** 401 and 403 as RFC 7807 problem+json, consistent with every downstream service. */
@Component
public class SecurityProblemHandlers {

    private final ObjectMapper objectMapper;

    public SecurityProblemHandlers(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public ServerAuthenticationEntryPoint entryPoint() {
        return (exchange, ex) -> write(exchange, HttpStatus.UNAUTHORIZED, "unauthorized", "Unauthorized",
                "A valid bearer access token is required");
    }

    public ServerAccessDeniedHandler accessDenied() {
        return (exchange, ex) -> write(exchange, HttpStatus.FORBIDDEN, "forbidden", "Forbidden",
                "The access token does not grant access to this resource");
    }

    private Mono<Void> write(ServerWebExchange exchange, HttpStatus status, String code, String title, String detail) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        if (status == HttpStatus.UNAUTHORIZED) {
            response.getHeaders().set(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        }
        String correlationId = response.getHeaders().getFirst(CorrelationIdWebFilter.HEADER);
        Map<String, Object> body = Map.of(
                "type", "urn:problem-type:gateway:" + code,
                "title", title,
                "status", status.value(),
                "detail", detail,
                "code", code,
                "correlationId", correlationId == null ? "" : correlationId,
                "timestamp", Instant.now().toString());
        try {
            byte[] bytes = objectMapper.writeValueAsBytes(body);
            return response.writeWith(Mono.just(response.bufferFactory().wrap(bytes)));
        } catch (JsonProcessingException e) {
            return response.setComplete();
        }
    }
}
