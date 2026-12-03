package com.sepaplatform.payment.ledger;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sepaplatform.payment.config.LedgerProperties;
import com.sepaplatform.payment.domain.Payment;
import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Synchronous client for account-ledger-service. The ledger endpoints are idempotent by paymentId, so retrying
 * after a timeout is always safe.
 *
 * <ul>
 *   <li>{@link Rejected}: the ledger gave a definitive business answer (4xx) - do not retry.</li>
 *   <li>{@link Unavailable}: timeout, 5xx, 408 or 429 - the saga step is retried via message redelivery.</li>
 * </ul>
 */
@Component
public class LedgerClient {

    public static class Rejected extends RuntimeException {
        private final String code;

        public Rejected(String code, String message) {
            super(message);
            this.code = code;
        }

        public String code() {
            return code;
        }
    }

    public static class Unavailable extends RuntimeException {
        public Unavailable(String message, Throwable cause) {
            super(message, cause);
        }
    }

    record TransferRequest(UUID paymentId, String debtorIban, String creditorIban, BigDecimal amount,
                           String reference) {
    }

    private final RestClient client;
    private final ObjectMapper objectMapper;

    public LedgerClient(RestClient.Builder builder, LedgerProperties properties, ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(properties.readTimeout());
        this.client = builder
                .baseUrl(properties.baseUrl())
                .requestFactory(factory)
                .requestInterceptor((request, body, execution) -> {
                    String correlationId = MDC.get("correlationId");
                    if (correlationId != null) {
                        request.getHeaders().set("X-Correlation-ID", correlationId);
                    }
                    return execution.execute(request, body);
                })
                .build();
    }

    /** Settles the payment on the ledger (201 first time, 200 on idempotent replay). */
    public void settle(Payment payment) {
        call(() -> client.post().uri("/api/v1/transfers")
                .body(new TransferRequest(payment.getId(), payment.getDebtorIban(), payment.getCreditorIban(),
                        payment.getAmount(), payment.getReference()))
                .retrieve()
                .toBodilessEntity());
    }

    /** Saga compensation: reverses a settled transfer (idempotent). */
    public void reverse(UUID paymentId) {
        call(() -> client.post().uri("/api/v1/transfers/{id}/reversal", paymentId)
                .retrieve()
                .toBodilessEntity());
    }

    private void call(Runnable request) {
        try {
            request.run();
        } catch (HttpClientErrorException e) {
            if (isRetryable(e.getStatusCode())) {
                throw new Unavailable("Ledger returned " + e.getStatusCode(), e);
            }
            throw new Rejected(problemCode(e), "Ledger rejected the request: " + e.getStatusCode());
        } catch (RestClientResponseException e) {
            throw new Unavailable("Ledger error " + e.getStatusCode(), e);
        } catch (RestClientException e) {
            throw new Unavailable("Ledger unreachable: " + e.getMessage(), e);
        }
    }

    private static boolean isRetryable(HttpStatusCode status) {
        return status.value() == 408 || status.value() == 429;
    }

    private String problemCode(RestClientResponseException e) {
        try {
            JsonNode code = objectMapper.readTree(e.getResponseBodyAsString()).get("code");
            return code == null ? "ledger-rejected" : code.asText();
        } catch (Exception parseFailure) {
            return "ledger-rejected";
        }
    }
}
