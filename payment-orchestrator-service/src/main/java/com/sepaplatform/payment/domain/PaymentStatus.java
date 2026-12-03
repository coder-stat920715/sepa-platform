package com.sepaplatform.payment.domain;

public enum PaymentStatus {
    /** Accepted, waiting for fraud screening and settlement. */
    PENDING,
    /** Screened and settled on the ledger. */
    COMPLETED,
    /** Rejected by fraud screening before any money moved. */
    REJECTED,
    /** Approved, but the ledger refused settlement (e.g. insufficient funds). */
    FAILED,
    /** Settled, then rejected late: money was returned by the saga compensation. */
    REVERSED
}
