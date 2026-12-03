package com.sepaplatform.fraud.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "sanctioned_iban")
public class SanctionedIban {

    @Id
    @Column(length = 34)
    private String iban;

    @Column(nullable = false, length = 200)
    private String reason;

    @Column(name = "listed_at", nullable = false)
    private Instant listedAt;

    protected SanctionedIban() {
        // required by JPA
    }

    public SanctionedIban(String iban, String reason) {
        this.iban = iban;
        this.reason = reason;
        this.listedAt = Instant.now();
    }

    public String getIban() { return iban; }
    public String getReason() { return reason; }
    public Instant getListedAt() { return listedAt; }
}
