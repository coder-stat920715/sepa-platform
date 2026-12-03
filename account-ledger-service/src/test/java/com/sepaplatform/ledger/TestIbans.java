package com.sepaplatform.ledger;

import com.sepaplatform.ledger.validation.Ibans;
import java.util.concurrent.atomic.AtomicLong;

/** Generates unique, checksum-valid Dutch IBANs so tests never collide in the shared database. */
final class TestIbans {

    private static final AtomicLong SEQUENCE = new AtomicLong();

    private TestIbans() {
    }

    static String next() {
        String bban = "ABNA" + String.format("%010d", SEQUENCE.incrementAndGet());
        int checkDigits = 98 - Ibans.mod97(bban + "NL00");
        return "NL" + String.format("%02d", checkDigits) + bban;
    }
}
