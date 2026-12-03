package com.sepaplatform.fraud.rules;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

public interface VelocityStore {

    /**
     * Records the payment for the debtor and returns how many distinct payments that debtor made inside the
     * window, including this one. Recording the same paymentId twice must not count twice (message redelivery).
     */
    long recordAndCount(String debtorIban, UUID paymentId, Instant now, Duration window);
}
