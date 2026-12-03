package com.sepaplatform.common.events;

/** Azure Service Bus topology. Must match docker/servicebus/Config.json and the Phase 4 IaC. */
public final class Topics {

    public static final String PAYMENT_INITIATED = "payment-initiated";
    public static final String PAYMENT_DECISIONS = "payment-decisions";

    public static final String SUB_FRAUD_SCREENING = "fraud-screening";
    public static final String SUB_PAYMENT_ORCHESTRATOR = "payment-orchestrator";

    private Topics() {
    }
}
