package com.sepaplatform.common.events;

/** Value of the Service Bus message subject; consumers dispatch on it. */
public final class EventTypes {

    public static final String PAYMENT_INITIATED = "PaymentInitiatedEvent";
    public static final String PAYMENT_APPROVED = "PaymentApprovedEvent";
    public static final String PAYMENT_REJECTED = "PaymentRejectedEvent";

    private EventTypes() {
    }
}
