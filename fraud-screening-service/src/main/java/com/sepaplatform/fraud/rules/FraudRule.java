package com.sepaplatform.fraud.rules;

import com.sepaplatform.common.events.PaymentInitiatedEvent;
import java.util.Optional;

/** Strategy: add a rule by adding a @Component, the engine picks it up. */
public interface FraudRule {

    Optional<RuleViolation> evaluate(PaymentInitiatedEvent payment);
}
