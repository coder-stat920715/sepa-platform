package com.sepaplatform.payment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/** Saga state of one payment. Transitions are explicit and guarded; @Version protects concurrent updates. */
@Entity
@Table(name = "payment")
public class Payment {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.TIME)
    private UUID id;

    @Column(name = "idempotency_key", nullable = false, updatable = false, length = 64)
    private String idempotencyKey;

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
    private PaymentStatus status;

    @Column(name = "failure_reason", length = 200)
    private String failureReason;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Payment() {
        // required by JPA
    }

    public static Payment initiate(String idempotencyKey, String debtorIban, String creditorIban,
                                   BigDecimal amount, String currency, String reference) {
        Payment p = new Payment();
        p.idempotencyKey = idempotencyKey;
        p.debtorIban = debtorIban;
        p.creditorIban = creditorIban;
        p.amount = amount;
        p.currency = currency;
        p.reference = reference;
        p.status = PaymentStatus.PENDING;
        return p;
    }

    public void markCompleted() {
        require(PaymentStatus.PENDING);
        this.status = PaymentStatus.COMPLETED;
    }

    public void markRejected(String reason) {
        require(PaymentStatus.PENDING);
        this.status = PaymentStatus.REJECTED;
        this.failureReason = truncate(reason);
    }

    public void markFailed(String reason) {
        require(PaymentStatus.PENDING);
        this.status = PaymentStatus.FAILED;
        this.failureReason = truncate(reason);
    }

    public void markReversed(String reason) {
        require(PaymentStatus.COMPLETED);
        this.status = PaymentStatus.REVERSED;
        this.failureReason = truncate(reason);
    }

    private void require(PaymentStatus expected) {
        if (status != expected) {
            throw new IllegalStateException("Payment " + id + " is " + status + ", expected " + expected);
        }
    }

    private static String truncate(String text) {
        if (text == null) {
            return null;
        }
        return text.length() <= 200 ? text : text.substring(0, 200);
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getDebtorIban() { return debtorIban; }
    public String getCreditorIban() { return creditorIban; }
    public BigDecimal getAmount() { return amount; }
    public String getCurrency() { return currency; }
    public String getReference() { return reference; }
    public PaymentStatus getStatus() { return status; }
    public String getFailureReason() { return failureReason; }
    public long getVersion() { return version; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
