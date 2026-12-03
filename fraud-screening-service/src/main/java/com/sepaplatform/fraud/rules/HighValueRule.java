package com.sepaplatform.fraud.rules;

import com.sepaplatform.common.events.PaymentInitiatedEvent;
import com.sepaplatform.fraud.config.FraudProperties;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Rejects amounts strictly above the threshold (default EUR 10,000). */
@Component
public class HighValueRule implements FraudRule {

    public static final String CODE = "HIGH_VALUE";

    private final FraudProperties properties;

    public HighValueRule(FraudProperties properties) {
        this.properties = properties;
    }

    @Override
    public Optional<RuleViolation> evaluate(PaymentInitiatedEvent payment) {
        if (payment.amount().compareTo(properties.highValueThreshold()) > 0) {
            return Optional.of(new RuleViolation(CODE,
                    "Amount exceeds the " + properties.highValueThreshold().toPlainString() + " EUR threshold"));
        }
        return Optional.empty();
    }
}
