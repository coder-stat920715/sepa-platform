package com.sepaplatform.fraud.rules;

import com.sepaplatform.common.events.PaymentInitiatedEvent;
import com.sepaplatform.fraud.domain.SanctionedIban;
import com.sepaplatform.fraud.repository.SanctionedIbanRepository;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Rejects payments where the debtor or the creditor IBAN is on the sanctions list. */
@Component
public class SanctionedIbanRule implements FraudRule {

    public static final String CODE = "SANCTIONED_IBAN";

    private final SanctionedIbanRepository repository;

    public SanctionedIbanRule(SanctionedIbanRepository repository) {
        this.repository = repository;
    }

    @Override
    public Optional<RuleViolation> evaluate(PaymentInitiatedEvent payment) {
        Set<String> hits = repository.findAllById(List.of(payment.debtorIban(), payment.creditorIban())).stream()
                .map(SanctionedIban::getIban)
                .collect(Collectors.toSet());
        if (hits.isEmpty()) {
            return Optional.empty();
        }
        // never echo the IBAN itself: say which side matched
        String side = hits.contains(payment.debtorIban()) && hits.contains(payment.creditorIban()) ? "debtor and creditor"
                : hits.contains(payment.debtorIban()) ? "debtor" : "creditor";
        return Optional.of(new RuleViolation(CODE, "Sanctioned IBAN on the " + side + " side"));
    }
}
