package com.sepaplatform.ledger.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * Settlement record keyed by the payment id issued by the orchestrator. The primary key doubles as the
 * idempotency guard: the same payment can never be settled twice.
 */
@Entity
@Table(name = "transfer")
public class Transfer implements Persistable<UUID> {

    @Id
    @Column(name = "payment_id")
    private UUID paymentId;

    @Column(name = "debtor_iban", nullable = false, updatable = false, length = 34)
    private String debtorIban;

    @Column(name = "creditor_iban", nullable = false, updatable = false, length = 34)
    private String creditorIban;

    @Column(nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, updatable = false, length = 3)
    private String currency;

    @Column(updatable = false, length = 140)
    private String reference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private TransferStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "reversed_at")
    private Instant reversedAt;

    // Assigned identifiers: tell Spring Data to INSERT instead of SELECT-then-merge.
    @Transient
    private boolean isNew = true;

    protected Transfer() {
        // required by JPA
    }

    public static Transfer settled(UUID paymentId, String debtorIban, String creditorIban,
                                   BigDecimal amount, String currency, String reference) {
        Transfer t = new Transfer();
        t.paymentId = paymentId;
        t.debtorIban = debtorIban;
        t.creditorIban = creditorIban;
        t.amount = amount;
        t.currency = currency;
        t.reference = reference;
        t.status = TransferStatus.SETTLED;
        t.createdAt = Instant.now();
        return t;
    }

    public void markReversed() {
        this.status = TransferStatus.REVERSED;
        this.reversedAt = Instant.now();
    }

    @Override
    public UUID getId() { return paymentId; }

    @Override
    public boolean isNew() { return isNew; }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    public UUID getPaymentId() { return paymentId; }
    public String getDebtorIban() { return debtorIban; }
    public String getCreditorIban() { return creditorIban; }
    public BigDecimal getAmount() { return amount; }
    public String getCurrency() { return currency; }
    public String getReference() { return reference; }
    public TransferStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getReversedAt() { return reversedAt; }
}
