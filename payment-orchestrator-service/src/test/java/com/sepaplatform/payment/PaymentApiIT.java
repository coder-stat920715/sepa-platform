package com.sepaplatform.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sepaplatform.common.events.EventTypes;
import com.sepaplatform.common.events.Topics;
import com.sepaplatform.common.messaging.InMemoryEventPublisher;
import com.sepaplatform.common.messaging.OutgoingMessage;
import com.sepaplatform.common.outbox.OutboxEvent;
import com.sepaplatform.common.outbox.OutboxEventRepository;
import com.sepaplatform.payment.service.PaymentException;
import com.sepaplatform.payment.service.PaymentService;
import com.sepaplatform.payment.service.PaymentService.PaymentResult;
import com.sepaplatform.payment.web.PaymentDtos.InitiatePaymentRequest;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

@Disabled
class PaymentApiIT extends AbstractIntegrationIT {

    private static final String DEBTOR = "NL91ABNA0417164300";
    private static final String CREDITOR = "DE89370400440532013000";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired InMemoryEventPublisher publisher;
    @Autowired OutboxEventRepository outboxRepository;
    @Autowired PaymentService paymentService;

    @Test
    void acceptedPaymentIsPublishedThroughTheOutbox() throws Exception {
        MvcResult result = post(UUID.randomUUID().toString(), body("25.00"))
                .andExpect(status().isAccepted())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();
        UUID paymentId = UUID.fromString(json(result).get("paymentId").asText());

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            List<OutgoingMessage> sent = messagesFor(paymentId);
            assertThat(sent).hasSize(1);
            assertThat(sent.get(0).topic()).isEqualTo(Topics.PAYMENT_INITIATED);
            assertThat(sent.get(0).eventType()).isEqualTo(EventTypes.PAYMENT_INITIATED);
            assertThat(sent.get(0).payload()).contains(DEBTOR).contains("25.00");
        });
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            List<OutboxEvent> rows = outboxRepository.findAll().stream()
                    .filter(e -> e.getAggregateId().equals(paymentId)).toList();
            assertThat(rows).hasSize(1);
            assertThat(rows.get(0).getPublishedAt()).isNotNull();
        });

        mvc.perform(get("/api/v1/payments/" + paymentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentId").value(paymentId.toString()));
    }

    @Test
    void retryWithSameKeyReturnsOriginalResponseAndPublishesOnce() throws Exception {
        String key = UUID.randomUUID().toString();
        MvcResult first = post(key, body("30.00")).andExpect(status().isAccepted()).andReturn();
        MvcResult second = post(key, body("30.00"))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andReturn();

        UUID paymentId = UUID.fromString(json(first).get("paymentId").asText());
        assertThat(json(second).get("paymentId").asText()).isEqualTo(paymentId.toString());

        await().atMost(Duration.ofSeconds(10)).until(() -> messagesFor(paymentId).size() == 1);
        Thread.sleep(600); // give the relay a few more polls: still exactly one message
        assertThat(messagesFor(paymentId)).hasSize(1);
    }

    @Test
    void sameKeyWithDifferentBodyReturns422() throws Exception {
        String key = UUID.randomUUID().toString();
        post(key, body("30.00")).andExpect(status().isAccepted());

        post(key, body("31.00"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("idempotency-key-reused"));
    }

    @Test
    void missingIdempotencyKeyReturns400() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/payments")
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body("5.00"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid-payment"));
    }

    @Test
    void invalidIbanReturns400WithFieldErrors() throws Exception {
        Map<String, Object> body = body("5.00");
        body.put("debtorIban", "NL00BAD");
        post(UUID.randomUUID().toString(), body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation-failed"))
                .andExpect(jsonPath("$.errors[0].field").value("debtorIban"));
    }

    @Test
    void amountAboveSepaInstantLimitIsRejected() throws Exception {
        post(UUID.randomUUID().toString(), body("100000.01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("amount"));
    }

    @Test
    void unknownPaymentReturns404() throws Exception {
        mvc.perform(get("/api/v1/payments/" + UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("payment-not-found"));
    }

    @Test
    void concurrentRequestsWithSameKeyCreateExactlyOnePayment() throws Exception {
        String key = UUID.randomUUID().toString();
        InitiatePaymentRequest request = new InitiatePaymentRequest(DEBTOR, CREDITOR, new BigDecimal("12.00"), "EUR", "race");
        CountDownLatch gate = new CountDownLatch(1);

        List<Future<PaymentResult>> futures = new ArrayList<>();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 10; i++) {
                futures.add(executor.submit(() -> {
                    gate.await();
                    return paymentService.initiate(key, request);
                }));
            }
            gate.countDown();
        }

        int created = 0;
        UUID paymentId = null;
        for (Future<PaymentResult> future : futures) {
            try {
                PaymentResult result = future.get(30, TimeUnit.SECONDS);
                if (!result.replayed()) {
                    created++;
                }
                if (paymentId == null) {
                    paymentId = result.response().paymentId();
                }
                assertThat(result.response().paymentId()).isEqualTo(paymentId);
            } catch (java.util.concurrent.ExecutionException e) {
                // losers may be told "in progress, retry": acceptable, never a second payment
                assertThat(e.getCause()).isInstanceOf(PaymentException.RequestInProgress.class);
            }
        }
        assertThat(created).isEqualTo(1);
        UUID id = paymentId;
        await().atMost(Duration.ofSeconds(10)).until(() -> messagesFor(id).size() == 1);
    }

    // ---------- helpers ----------

    private Map<String, Object> body(String amount) {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("debtorIban", DEBTOR);
        body.put("creditorIban", CREDITOR);
        body.put("amount", new BigDecimal(amount));
        body.put("currency", "EUR");
        body.put("reference", "invoice");
        return body;
    }

    private ResultActions post(String key, Map<String, Object> body) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/payments")
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    private JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private List<OutgoingMessage> messagesFor(UUID paymentId) {
        return publisher.messages().stream().filter(m -> m.payload().contains(paymentId.toString())).toList();
    }
}
