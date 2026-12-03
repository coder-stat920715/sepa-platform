package com.sepaplatform.fraud.rules;

import java.util.List;
import java.util.stream.Collectors;

public record ScreeningResult(List<RuleViolation> violations) {

    public boolean approved() {
        return violations.isEmpty();
    }

    public String reasonCodes() {
        return violations.stream().map(RuleViolation::code).collect(Collectors.joining(","));
    }

    public String reasonDetail() {
        return violations.stream().map(RuleViolation::detail).collect(Collectors.joining("; "));
    }
}
