package com.sepaplatform.fraud.rules;

import com.sepaplatform.common.events.PaymentInitiatedEvent;
import com.sepaplatform.fraud.config.FraudProperties;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Rejects a debtor who initiates more than N payments inside the sliding window (default 5 per 60s). */
@Component
public class VelocityRule implements FraudRule {

    public static final String CODE = "VELOCITY";

    private final VelocityStore store;
    private final FraudProperties properties;

    public VelocityRule(VelocityStore store, FraudProperties properties) {
        this.store = store;
        this.properties = properties;
    }

    @Override
    public Optional<RuleViolation> evaluate(PaymentInitiatedEvent payment) {
        long count = store.recordAndCount(payment.debtorIban(), payment.paymentId(), Instant.now(),
                properties.velocityWindow());
        if (count > properties.velocityMaxPayments()) {
            return Optional.of(new RuleViolation(CODE, count + " payments within "
                    + properties.velocityWindow().toSeconds() + "s exceeds the limit of "
                    + properties.velocityMaxPayments()));
        }
        return Optional.empty();
    }
}
