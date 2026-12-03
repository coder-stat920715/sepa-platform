package com.sepaplatform.payment.service;

import com.sepaplatform.payment.web.PaymentDtos.PaymentResponse;

/** Outcome of trying to claim an Idempotency-Key. Sealed: callers must handle every case. */
public sealed interface Reservation {

    /** First time we see this key: the caller owns it and must process the request. */
    record Acquired() implements Reservation {
    }

    /** Same key and body is being processed by another request right now. */
    record InProgress() implements Reservation {
    }

    /** Same key and body already finished: return the stored response. */
    record Replay(PaymentResponse response) implements Reservation {
    }

    /** Same key but a different body: client bug. */
    record Mismatch() implements Reservation {
    }
}
