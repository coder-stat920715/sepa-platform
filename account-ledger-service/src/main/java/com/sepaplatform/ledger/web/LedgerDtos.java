package com.sepaplatform.ledger.web;

import com.sepaplatform.ledger.domain.Account;
import com.sepaplatform.ledger.domain.AccountStatus;
import com.sepaplatform.ledger.domain.EntryType;
import com.sepaplatform.ledger.domain.LedgerEntry;
import com.sepaplatform.ledger.domain.Transfer;
import com.sepaplatform.ledger.domain.TransferStatus;
import com.sepaplatform.ledger.validation.ValidIban;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/** API contract types. Java records: immutable, no boilerplate, validated by Bean Validation. */
public final class LedgerDtos {

    private LedgerDtos() {
    }

    public record CreateAccountRequest(
            @NotBlank @ValidIban String iban,
            @NotBlank @Size(max = 140) String ownerName,
            @Pattern(regexp = "EUR", message = "only EUR is supported") String currency) {

        public CreateAccountRequest {
            if (currency == null) {
                currency = "EUR";
            }
        }
    }

    public record DepositRequest(
            @NotNull @DecimalMin("0.01") @Digits(integer = 15, fraction = 2) BigDecimal amount,
            @Size(max = 140) String reference) {
    }

    public record StatusUpdateRequest(@NotNull AccountStatus status) {
    }

    public record TransferRequest(
            @NotNull UUID paymentId,
            @NotBlank @ValidIban String debtorIban,
            @NotBlank @ValidIban String creditorIban,
            @NotNull @DecimalMin("0.01") @Digits(integer = 15, fraction = 2) BigDecimal amount,
            @Size(max = 140) String reference) {
    }

    public record AccountResponse(
            UUID id, String iban, String ownerName, String currency, BigDecimal balance,
            AccountStatus status, long version, Instant createdAt, Instant updatedAt) {

        public static AccountResponse from(Account a) {
            return new AccountResponse(a.getId(), a.getIban(), a.getOwnerName(), a.getCurrency(), a.getBalance(),
                    a.getStatus(), a.getVersion(), a.getCreatedAt(), a.getUpdatedAt());
        }
    }

    public record LedgerEntryResponse(
            UUID id, UUID transactionId, EntryType entryType, BigDecimal amount,
            BigDecimal balanceAfter, String reference, Instant createdAt) {

        public static LedgerEntryResponse from(LedgerEntry e) {
            return new LedgerEntryResponse(e.getId(), e.getTransactionId(), e.getEntryType(), e.getAmount(),
                    e.getBalanceAfter(), e.getReference(), e.getCreatedAt());
        }
    }

    public record TransferResponse(
            UUID paymentId, String debtorIban, String creditorIban, BigDecimal amount, String currency,
            String reference, TransferStatus status, Instant createdAt, Instant reversedAt) {

        public static TransferResponse from(Transfer t) {
            return new TransferResponse(t.getPaymentId(), t.getDebtorIban(), t.getCreditorIban(), t.getAmount(),
                    t.getCurrency(), t.getReference(), t.getStatus(), t.getCreatedAt(), t.getReversedAt());
        }
    }

    public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

        public static <S, T> PageResponse<T> of(Page<S> page, Function<S, T> mapper) {
            return new PageResponse<>(page.getContent().stream().map(mapper).toList(),
                    page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
        }
    }
}
