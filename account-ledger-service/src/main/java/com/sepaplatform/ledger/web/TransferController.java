package com.sepaplatform.ledger.web;

import com.sepaplatform.ledger.service.TransferService;
import com.sepaplatform.ledger.service.TransferService.TransferOutcome;
import com.sepaplatform.ledger.web.LedgerDtos.TransferRequest;
import com.sepaplatform.ledger.web.LedgerDtos.TransferResponse;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

@RestController
@RequestMapping("/api/v1/transfers")
@Tag(name = "Transfers", description = "Idempotent settlement and compensation of payments")
public class TransferController {

    private final TransferService transferService;

    public TransferController(TransferService transferService) {
        this.transferService = transferService;
    }

    @PostMapping
    @Operation(summary = "Settle a payment: 201 when new, 200 when the paymentId was already settled (idempotent replay)")
    public ResponseEntity<TransferResponse> settle(@Valid @RequestBody TransferRequest request) {
        TransferOutcome outcome = transferService.settle(request);
        if (outcome.replayed()) {
            return ResponseEntity.ok(outcome.transfer());
        }
        URI location = UriComponentsBuilder.fromPath("/api/v1/transfers/{id}")
                .buildAndExpand(outcome.transfer().paymentId()).toUri();
        return ResponseEntity.created(location).body(outcome.transfer());
    }

    @GetMapping("/{paymentId}")
    @Operation(summary = "Get a settled transfer")
    public TransferResponse get(@PathVariable UUID paymentId) {
        return transferService.get(paymentId);
    }

    @PostMapping("/{paymentId}/reversal")
    @Operation(summary = "Saga compensation: reverse a settled transfer (idempotent)")
    public TransferResponse reverse(@PathVariable UUID paymentId) {
        return transferService.reverse(paymentId);
    }
}
