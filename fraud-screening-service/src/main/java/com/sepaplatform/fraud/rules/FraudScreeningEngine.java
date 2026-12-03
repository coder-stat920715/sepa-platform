package com.sepaplatform.fraud.rules;

import com.sepaplatform.common.events.PaymentInitiatedEvent;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Runs every rule (no short-circuit, so the decision lists all reasons and velocity always records). */
@Component
public class FraudScreeningEngine {

    private final List<FraudRule> rules;

    public FraudScreeningEngine(List<FraudRule> rules) {
        this.rules = rules;
    }

    public ScreeningResult screen(PaymentInitiatedEvent payment) {
        List<RuleViolation> violations = rules.stream()
                .map(rule -> rule.evaluate(payment))
                .flatMap(Optional::stream)
                .toList();
        return new ScreeningResult(violations);
    }
}
