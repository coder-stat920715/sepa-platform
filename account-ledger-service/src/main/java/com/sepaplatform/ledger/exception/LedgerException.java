package com.sepaplatform.ledger.exception;

import com.sepaplatform.ledger.validation.Ibans;
import java.util.UUID;

/**
 * Sealed hierarchy of business errors. Sealing lets the GlobalExceptionHandler use an exhaustive
 * pattern-matching switch: adding a new subtype without mapping it to an HTTP problem fails compilation.
 * IBANs are masked in messages because they are personal data under GDPR.
 */
public abstract sealed class LedgerException extends RuntimeException
        permits LedgerException.AccountNotFound,
                LedgerException.TransferNotFound,
                LedgerException.DuplicateAccount,
                LedgerException.InsufficientFunds,
                LedgerException.AccountNotActive,
                LedgerException.InvalidRequest,
                LedgerException.IdempotencyConflict {

    protected LedgerException(String message) {
        super(message);
    }

    public static final class AccountNotFound extends LedgerException {
        public AccountNotFound(String iban) {
            super("No account found for IBAN " + Ibans.mask(iban));
        }
    }

    public static final class TransferNotFound extends LedgerException {
        public TransferNotFound(UUID paymentId) {
            super("No transfer found for payment " + paymentId);
        }
    }

    public static final class DuplicateAccount extends LedgerException {
        public DuplicateAccount(String iban) {
            super("An account already exists for IBAN " + Ibans.mask(iban));
        }
    }

    public static final class InsufficientFunds extends LedgerException {
        public InsufficientFunds(String iban) {
            super("Insufficient funds on account " + Ibans.mask(iban));
        }
    }

    public static final class AccountNotActive extends LedgerException {
        public AccountNotActive(String iban, String status) {
            super("Account " + Ibans.mask(iban) + " is " + status);
        }
    }

    public static final class InvalidRequest extends LedgerException {
        public InvalidRequest(String message) {
            super(message);
        }
    }

    public static final class IdempotencyConflict extends LedgerException {
        public IdempotencyConflict(UUID paymentId) {
            super("Payment " + paymentId + " was already processed with different details");
        }
    }
}
