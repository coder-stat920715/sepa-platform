package com.sepaplatform.ledger.domain;

import com.sepaplatform.ledger.exception.LedgerException;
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

/**
 * Aggregate root for a customer account. All balance mutations go through {@link #credit} / {@link #debit}
 * so that business invariants (active status, no overdraft, 2-decimal amounts) live in one place.
 *
 * <p>Concurrency: {@code @Version} gives optimistic locking for low-contention operations (deposits, status
 * changes). High-contention transfers additionally take a pessimistic row lock (see TransferService).
 */
@Entity
@Table(name = "account")
public class Account {

    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.TIME)
    private UUID id;

    @Column(nullable = false, updatable = false, length = 34)
    private String iban;

    @Column(name = "owner_name", nullable = false, length = 140)
    private String ownerName;

    @Column(nullable = false, updatable = false, length = 3)
    private String currency;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private AccountStatus status;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Account() {
        // required by JPA
    }

    private Account(String iban, String ownerName, String currency) {
        this.iban = iban;
        this.ownerName = ownerName;
        this.currency = currency;
        this.balance = BigDecimal.ZERO.setScale(2);
        this.status = AccountStatus.ACTIVE;
    }

    public static Account open(String iban, String ownerName, String currency) {
        return new Account(iban, ownerName, currency);
    }

    public void credit(BigDecimal amount) {
        requireValidAmount(amount);
        requireActive();
        this.balance = balance.add(amount);
    }

    public void debit(BigDecimal amount) {
        requireValidAmount(amount);
        requireActive();
        if (balance.compareTo(amount) < 0) {
            throw new LedgerException.InsufficientFunds(iban);
        }
        this.balance = balance.subtract(amount);
    }

    public void changeStatus(AccountStatus target) {
        if (status == AccountStatus.CLOSED) {
            throw new LedgerException.InvalidRequest("A closed account cannot change status");
        }
        if (target == AccountStatus.CLOSED && balance.signum() != 0) {
            throw new LedgerException.InvalidRequest("An account can only be closed when its balance is zero");
        }
        this.status = target;
    }

    private void requireActive() {
        if (status != AccountStatus.ACTIVE) {
            throw new LedgerException.AccountNotActive(iban, status.name());
        }
    }

    private static void requireValidAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0 || amount.scale() > 2) {
            throw new LedgerException.InvalidRequest("Amount must be positive with at most 2 decimal places");
        }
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
    public String getIban() { return iban; }
    public String getOwnerName() { return ownerName; }
    public String getCurrency() { return currency; }
    public BigDecimal getBalance() { return balance; }
    public AccountStatus getStatus() { return status; }
    public long getVersion() { return version; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
