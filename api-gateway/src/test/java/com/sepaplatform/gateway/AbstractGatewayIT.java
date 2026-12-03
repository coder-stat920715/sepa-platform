package com.sepaplatform.gateway;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers;
import org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.JwtMutator;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.GenericContainer;

/**
 * Real Redis (rate limiter) and a tiny in-JVM upstream that echoes what the gateway forwarded. Concrete tests declare
 * their own @SpringBootTest and upstream URLs.
 */
abstract class AbstractGatewayIT {

    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
    static final HttpServer UPSTREAM;

    static {
        try {
            REDIS.start();
        } catch (RuntimeException e) {
            throw new IllegalStateException(
                    "Testcontainers could not start Redis. Check that Docker is running (run: docker ps). "
                            + "Docker Engine 29+ needs -Dapi.version=1.44 (set by this build; override with -Ddocker.api.version=...). "
                            + "The root cause is in the \"Caused by\" section below.", e);
        }
        UPSTREAM = startUpstream();
    }

    static void redisProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    static String upstreamUrl() {
        return "http://127.0.0.1:" + UPSTREAM.getAddress().getPort();
    }

    /** Echoes path, method and the correlation id header it received, and sets its own X-Correlation-ID response header. */
    private static HttpServer startUpstream() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                String correlationId = exchange.getRequestHeaders().getFirst("X-Correlation-ID");
                String body = "{\"path\":\"" + exchange.getRequestURI().getPath() + "\",\"method\":\""
                        + exchange.getRequestMethod() + "\",\"correlationId\":\""
                        + (correlationId == null ? "" : correlationId) + "\",\"cookie\":\""
                        + (exchange.getRequestHeaders().getFirst("Cookie") == null ? "" : "present") + "\"}";
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                if (correlationId != null) {
                    exchange.getResponseHeaders().add("X-Correlation-ID", correlationId);
                }
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            });
            server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException("Cannot start test upstream", e);
        }
    }

    static JwtMutator jwt(String subject, String... scopes) {
        GrantedAuthority[] authorities = java.util.Arrays.stream(scopes)
                .map(scope -> (GrantedAuthority) new SimpleGrantedAuthority("SCOPE_" + scope))
                .toArray(GrantedAuthority[]::new);
        return SecurityMockServerConfigurers.mockJwt().jwt(j -> j.subject(subject)).authorities(authorities);
    }
}
