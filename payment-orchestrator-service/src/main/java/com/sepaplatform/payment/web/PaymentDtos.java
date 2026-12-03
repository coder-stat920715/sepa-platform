package com.sepaplatform.payment.web;

import com.sepaplatform.common.iban.ValidIban;
import com.sepaplatform.payment.domain.Payment;
import com.sepaplatform.payment.domain.PaymentStatus;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class PaymentDtos {

    private PaymentDtos() {
    }

    /** SEPA Instant Credit Transfer limit is EUR 100,000 per payment. */
    public record InitiatePaymentRequest(
            @NotBlank @ValidIban String debtorIban,
            @NotBlank @ValidIban String creditorIban,
            @NotNull @DecimalMin("0.01") @DecimalMax("100000.00") @Digits(integer = 6, fraction = 2) BigDecimal amount,
            @Pattern(regexp = "EUR", message = "only EUR is supported") String currency,
            @Size(max = 140) String reference) {

        public InitiatePaymentRequest {
            if (currency == null) {
                currency = "EUR";
            }
        }
    }

    public record PaymentResponse(
            UUID paymentId, PaymentStatus status, String debtorIban, String creditorIban, BigDecimal amount,
            String currency, String reference, String failureReason, Instant createdAt, Instant updatedAt) {

        public static PaymentResponse from(Payment p) {
            return new PaymentResponse(p.getId(), p.getStatus(), p.getDebtorIban(), p.getCreditorIban(), p.getAmount(),
                    p.getCurrency(), p.getReference(), p.getFailureReason(), p.getCreatedAt(), p.getUpdatedAt());
        }
    }
}
