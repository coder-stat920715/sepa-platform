package com.sepaplatform.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sepaplatform.common.events.EventTypes;
import com.sepaplatform.common.events.PaymentInitiatedEvent;
import com.sepaplatform.common.events.Topics;
import com.sepaplatform.common.outbox.OutboxService;
import com.sepaplatform.payment.domain.Payment;
import com.sepaplatform.payment.domain.PaymentStatus;
import com.sepaplatform.payment.repository.PaymentRepository;
import com.sepaplatform.payment.service.PaymentService.PaymentResult;
import com.sepaplatform.payment.web.PaymentDtos.InitiatePaymentRequest;
import com.sepaplatform.payment.web.PaymentDtos.PaymentResponse;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

@ExtendWith(MockitoExtension.class)
@Disabled
class PaymentServiceTest {

    private static final String KEY = "key-123";
    private static final String DEBTOR = "NL91ABNA0417164300";
    private static final String CREDITOR = "DE89370400440532013000";
    private static final UUID PAYMENT_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @Mock PaymentRepository payments;
    @Mock OutboxService outbox;
    @Mock IdempotencyStore idempotency;

    private PaymentService service;

    @BeforeEach
    void setUp() {
        service = new PaymentService(payments, outbox, idempotency, mock(PlatformTransactionManager.class));
    }

    private static InitiatePaymentRequest request(String amount) {
        return new InitiatePaymentRequest(DEBTOR, CREDITOR, new BigDecimal(amount), "EUR", "invoice 7");
    }

    private void stubSave() {
        when(payments.saveAndFlush(any(Payment.class))).thenAnswer(invocation -> {
            Payment p = invocation.getArgument(0);
            ReflectionTestUtils.setField(p, "id", PAYMENT_ID);
            return p;
        });
    }

    @Test
    void newPaymentIsPersistedTogetherWithItsOutboxEvent() {
        when(idempotency.reserve(eq(KEY), anyString())).thenReturn(new Reservation.Acquired());
        stubSave();

        PaymentResult result = service.initiate(KEY, request("10.00"));

        assertThat(result.replayed()).isFalse();
        assertThat(result.response().status()).isEqualTo(PaymentStatus.PENDING);
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(outbox).enqueue(any(UUID.class), eq(PAYMENT_ID), eq(Topics.PAYMENT_INITIATED),
                eq(EventTypes.PAYMENT_INITIATED), event.capture());
        assertThat(event.getValue()).isInstanceOf(PaymentInitiatedEvent.class);
        assertThat(((PaymentInitiatedEvent) event.getValue()).amount()).isEqualByComparingTo("10.00");
        verify(idempotency).complete(eq(KEY), anyString(), any(PaymentResponse.class));
    }

    @Test
    void replayReturnsStoredResponseWithoutTouchingTheDatabase() {
        PaymentResponse stored = new PaymentResponse(PAYMENT_ID, PaymentStatus.PENDING, DEBTOR, CREDITOR,
                new BigDecimal("10.00"), "EUR", "invoice 7", null, Instant.now(), Instant.now());
        when(idempotency.reserve(eq(KEY), anyString())).thenReturn(new Reservation.Replay(stored));

        PaymentResult result = service.initiate(KEY, request("10.00"));

        assertThat(result.replayed()).isTrue();
        assertThat(result.response()).isEqualTo(stored);
        verify(payments, never()).saveAndFlush(any());
        verify(outbox, never()).enqueue(any(), any(), anyString(), anyString(), any());
    }

    @Test
    void sameKeyWithDifferentBodyIsRejected() {
        when(idempotency.reserve(eq(KEY), anyString())).thenReturn(new Reservation.Mismatch());
        assertThatThrownBy(() -> service.initiate(KEY, request("10.00")))
                .isInstanceOf(PaymentException.IdempotencyKeyReused.class);
    }

    @Test
    void concurrentRequestWithSameKeyIsToldToRetry() {
        when(idempotency.reserve(eq(KEY), anyString())).thenReturn(new Reservation.InProgress());
        assertThatThrownBy(() -> service.initiate(KEY, request("10.00")))
                .isInstanceOf(PaymentException.RequestInProgress.class);
    }

    @Test
    void failureReleasesTheKeySoTheClientCanRetry() {
        when(idempotency.reserve(eq(KEY), anyString())).thenReturn(new Reservation.Acquired());
        when(payments.saveAndFlush(any(Payment.class))).thenThrow(new IllegalStateException("db down"));

        assertThatThrownBy(() -> service.initiate(KEY, request("10.00"))).isInstanceOf(IllegalStateException.class);

        verify(idempotency).release(KEY);
        verify(idempotency, never()).complete(anyString(), anyString(), any());
    }

    @Test
    void databaseUniqueConstraintCoversARedisOutage() {
        Payment existing = Payment.initiate(KEY, DEBTOR, CREDITOR, new BigDecimal("10.00"), "EUR", "invoice 7");
        ReflectionTestUtils.setField(existing, "id", PAYMENT_ID);
        when(idempotency.reserve(eq(KEY), anyString())).thenReturn(new Reservation.Acquired());
        when(payments.saveAndFlush(any(Payment.class))).thenThrow(new DataIntegrityViolationException("uq"));
        when(payments.findByIdempotencyKey(KEY)).thenReturn(Optional.of(existing));

        PaymentResult result = service.initiate(KEY, request("10.00"));

        assertThat(result.replayed()).isTrue();
        assertThat(result.response().paymentId()).isEqualTo(PAYMENT_ID);
    }

    @Test
    void sameDebtorAndCreditorIsRejectedBeforeAnyIO() {
        InitiatePaymentRequest same = new InitiatePaymentRequest(DEBTOR, DEBTOR, new BigDecimal("1.00"), "EUR", null);
        assertThatThrownBy(() -> service.initiate(KEY, same)).isInstanceOf(PaymentException.InvalidPayment.class);
    }

    @Test
    void missingOrMalformedIdempotencyKeyIsRejected() {
        assertThatThrownBy(() -> service.initiate(null, request("1.00")))
                .isInstanceOf(PaymentException.InvalidPayment.class);
        assertThatThrownBy(() -> service.initiate("bad key!", request("1.00")))
                .isInstanceOf(PaymentException.InvalidPayment.class);
    }
}
