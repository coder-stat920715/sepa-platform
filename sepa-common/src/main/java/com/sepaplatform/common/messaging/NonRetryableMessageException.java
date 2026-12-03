package com.sepaplatform.common.messaging;

/** Poison message: retrying cannot help, so the listener dead-letters it immediately. */
public class NonRetryableMessageException extends RuntimeException {

    public NonRetryableMessageException(String message) {
        super(message);
    }

    public NonRetryableMessageException(String message, Throwable cause) {
        super(message, cause);
    }
}
