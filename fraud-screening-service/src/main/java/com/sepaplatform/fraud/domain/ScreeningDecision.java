package com.sepaplatform.fraud.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "screening_decision")
public class ScreeningDecision {

    @Id
    @Column(name = "payment_id")
    private UUID paymentId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Decision decision;

    @Column(name = "reason_codes", length = 200)
    private String reasonCodes;

    @Column(name = "reason_detail", length = 500)
    private String reasonDetail;

    @Column(name = "screened_at", nullable = false)
    private Instant screenedAt;

    protected ScreeningDecision() {
        // required by JPA
    }

    public static ScreeningDecision approved(UUID paymentId) {
        ScreeningDecision d = new ScreeningDecision();
        d.paymentId = paymentId;
        d.decision = Decision.APPROVED;
        d.screenedAt = Instant.now();
        return d;
    }

    public static ScreeningDecision rejected(UUID paymentId, String reasonCodes, String reasonDetail) {
        ScreeningDecision d = new ScreeningDecision();
        d.paymentId = paymentId;
        d.decision = Decision.REJECTED;
        d.reasonCodes = cut(reasonCodes, 200);
        d.reasonDetail = cut(reasonDetail, 500);
        d.screenedAt = Instant.now();
        return d;
    }

    private static String cut(String text, int max) {
        return text == null || text.length() <= max ? text : text.substring(0, max);
    }

    public UUID getPaymentId() { return paymentId; }
    public Decision getDecision() { return decision; }
    public String getReasonCodes() { return reasonCodes; }
    public String getReasonDetail() { return reasonDetail; }
    public Instant getScreenedAt() { return screenedAt; }
}
