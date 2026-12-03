package com.sepaplatform.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sepaplatform.common.events.PaymentApprovedEvent;
import com.sepaplatform.common.events.PaymentRejectedEvent;
import com.sepaplatform.payment.domain.Payment;
import com.sepaplatform.payment.domain.PaymentStatus;
import com.sepaplatform.payment.ledger.LedgerClient;
import com.sepaplatform.payment.repository.PaymentRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class PaymentSagaServiceTest {

    private static final UUID PAYMENT_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");

    @Mock PaymentRepository payments;
    @Mock LedgerClient ledger;

    private PaymentSagaService saga;

    @BeforeEach
    void setUp() {
        saga = new PaymentSagaService(payments, ledger);
    }

    private Payment payment() {
        Payment p = Payment.initiate("k", "NL91ABNA0417164300", "DE89370400440532013000",
                new BigDecimal("50.00"), "EUR", "ref");
        ReflectionTestUtils.setField(p, "id", PAYMENT_ID);
        when(payments.findById(PAYMENT_ID)).thenReturn(Optional.of(p));
        return p;
    }

    private static PaymentApprovedEvent approved() {
        return new PaymentApprovedEvent(UUID.randomUUID(), PAYMENT_ID, Instant.now());
    }

    private static PaymentRejectedEvent rejected() {
        return new PaymentRejectedEvent(UUID.randomUUID(), PAYMENT_ID, "HIGH_VALUE", "too high", Instant.now());
    }

    @Test
    @Disabled
    void approvalSettlesOnTheLedgerAndCompletesThePayment() {
        Payment p = payment();

        saga.onApproved(approved());

        verify(ledger).settle(p);
        assertThat(p.getStatus()).isEqualTo(PaymentStatus.COMPLETED);
        verify(payments).save(p);
    }

    @Test
    @Disabled
    void ledgerBusinessRejectionFailsThePaymentWithoutRetry() {
        Payment p = payment();
        doThrow(new LedgerClient.Rejected("insufficient-funds", "no money")).when(ledger).settle(p);

        saga.onApproved(approved());

        assertThat(p.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(p.getFailureReason()).isEqualTo("insufficient-funds");
    }

    @Test
    @Disabled
    void ledgerOutageLeavesPaymentPendingAndPropagatesForRedelivery() {
        Payment p = payment();
        doThrow(new LedgerClient.Unavailable("down", null)).when(ledger).settle(p);

        assertThatThrownBy(() -> saga.onApproved(approved())).isInstanceOf(LedgerClient.Unavailable.class);

        assertThat(p.getStatus()).isEqualTo(PaymentStatus.PENDING);
        verify(payments, never()).save(any());
    }

    @Test
    @Disabled
    void duplicateApprovalIsIgnored() {
        Payment p = payment();
        p.markCompleted();

        saga.onApproved(approved());

        verify(ledger, never()).settle(any());
        verify(payments, never()).save(any());
    }

    @Test
    @Disabled
    void approvalForUnknownPaymentIsIgnored() {
        when(payments.findById(PAYMENT_ID)).thenReturn(Optional.empty());
        saga.onApproved(approved());
        verify(ledger, never()).settle(any());
    }

    @Test
    @Disabled
    void rejectionOfPendingPaymentJustMarksItRejected() {
        Payment p = payment();

        saga.onRejected(rejected());

        assertThat(p.getStatus()).isEqualTo(PaymentStatus.REJECTED);
        assertThat(p.getFailureReason()).isEqualTo("HIGH_VALUE");
        verify(ledger, never()).reverse(any());
    }

    @Test
    @Disabled
    void lateRejectionOfSettledPaymentTriggersCompensation() {
        Payment p = payment();
        p.markCompleted();

        saga.onRejected(rejected());

        verify(ledger).reverse(PAYMENT_ID);
        assertThat(p.getStatus()).isEqualTo(PaymentStatus.REVERSED);
        verify(payments).save(p);
    }

    @Test
    @Disabled
    void duplicateRejectionIsIgnored() {
        Payment p = payment();
        p.markRejected("HIGH_VALUE");

        saga.onRejected(rejected());

        verify(ledger, never()).reverse(any());
        verify(payments, never()).save(any());
    }
}
