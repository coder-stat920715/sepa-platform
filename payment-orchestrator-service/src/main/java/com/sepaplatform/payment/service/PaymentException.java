package com.sepaplatform.payment.service;

import java.util.UUID;

/** Sealed so the exception handler can switch exhaustively. */
public abstract sealed class PaymentException extends RuntimeException
        permits PaymentException.PaymentNotFound,
                PaymentException.InvalidPayment,
                PaymentException.RequestInProgress,
                PaymentException.IdempotencyKeyReused {

    protected PaymentException(String message) {
        super(message);
    }

    public static final class PaymentNotFound extends PaymentException {
        public PaymentNotFound(UUID id) {
            super("No payment found for id " + id);
        }
    }

    public static final class InvalidPayment extends PaymentException {
        public InvalidPayment(String message) {
            super(message);
        }
    }

    public static final class RequestInProgress extends PaymentException {
        public RequestInProgress() {
            super("A request with this Idempotency-Key is still being processed. Retry shortly.");
        }
    }

    public static final class IdempotencyKeyReused extends PaymentException {
        public IdempotencyKeyReused() {
            super("This Idempotency-Key was already used with a different request body");
        }
    }
}
