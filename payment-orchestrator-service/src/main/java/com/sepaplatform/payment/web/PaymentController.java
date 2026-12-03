package com.sepaplatform.payment.web;

import com.sepaplatform.payment.service.PaymentService;
import com.sepaplatform.payment.service.PaymentService.PaymentResult;
import com.sepaplatform.payment.web.PaymentDtos.InitiatePaymentRequest;
import com.sepaplatform.payment.web.PaymentDtos.PaymentResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

@RestController
@RequestMapping("/api/v1/payments")
@Tag(name = "Payments", description = "SEPA instant payment initiation")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping
    @Operation(summary = "Initiate a payment. Returns 202; poll GET for the final status. "
            + "Retrying with the same Idempotency-Key returns the original response (Idempotent-Replayed: true).")
    public ResponseEntity<PaymentResponse> initiate(
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody InitiatePaymentRequest request) {
        PaymentResult result = paymentService.initiate(idempotencyKey, request);
        URI location = UriComponentsBuilder.fromPath("/api/v1/payments/{id}")
                .buildAndExpand(result.response().paymentId()).toUri();
        ResponseEntity.BodyBuilder builder = ResponseEntity.accepted().location(location);
        if (result.replayed()) {
            builder.header("Idempotent-Replayed", "true");
        }
        return builder.body(result.response());
    }

    @GetMapping("/{paymentId}")
    @Operation(summary = "Get the current status of a payment")
    public PaymentResponse get(@PathVariable UUID paymentId) {
        return paymentService.get(paymentId);
    }
}
