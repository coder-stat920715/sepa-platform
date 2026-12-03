package com.sepaplatform.ledger.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sepaplatform.ledger.domain.Account;
import com.sepaplatform.ledger.domain.EntryType;
import com.sepaplatform.ledger.domain.LedgerEntry;
import com.sepaplatform.ledger.domain.Transfer;
import com.sepaplatform.ledger.exception.LedgerException;
import com.sepaplatform.ledger.repository.AccountRepository;
import com.sepaplatform.ledger.repository.LedgerEntryRepository;
import com.sepaplatform.ledger.repository.TransferRepository;
import com.sepaplatform.ledger.service.TransferService.TransferOutcome;
import com.sepaplatform.ledger.web.LedgerDtos.TransferRequest;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TransferServiceTest {

    private static final String DEBTOR = "NL91ABNA0417164300";
    private static final String CREDITOR = "DE89370400440532013000";
    private static final UUID PAYMENT_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Mock AccountRepository accounts;
    @Mock LedgerEntryRepository entries;
    @Mock TransferRepository transfers;

    private TransferService service;

    @BeforeEach
    void setUp() {
        service = new TransferService(accounts, entries, transfers);
    }

    private static Account funded(String iban, String balance) {
        Account account = Account.open(iban, "Owner", "EUR");
        account.credit(new BigDecimal(balance));
        return account;
    }

    private static TransferRequest request(String amount) {
        return new TransferRequest(PAYMENT_ID, DEBTOR, CREDITOR, new BigDecimal(amount), "invoice 42");
    }

    @Test
    void settleMovesFundsAndWritesBothLedgerEntries() {
        Account debtor = funded(DEBTOR, "100.00");
        Account creditor = funded(CREDITOR, "20.00");
        when(transfers.findById(PAYMENT_ID)).thenReturn(Optional.empty());
        when(accounts.findByIbanForUpdate(DEBTOR)).thenReturn(Optional.of(debtor));
        when(accounts.findByIbanForUpdate(CREDITOR)).thenReturn(Optional.of(creditor));

        TransferOutcome outcome = service.settle(request("30.00"));

        assertThat(outcome.replayed()).isFalse();
        assertThat(outcome.transfer().paymentId()).isEqualTo(PAYMENT_ID);
        assertThat(debtor.getBalance()).isEqualByComparingTo("70.00");
        assertThat(creditor.getBalance()).isEqualByComparingTo("50.00");

        ArgumentCaptor<LedgerEntry> captor = ArgumentCaptor.forClass(LedgerEntry.class);
        verify(entries, times(2)).save(captor.capture());
        assertThat(captor.getAllValues()).extracting(LedgerEntry::getEntryType)
                .containsExactlyInAnyOrder(EntryType.DEBIT, EntryType.CREDIT);
        verify(transfers).save(any(Transfer.class));
    }

    @Test
    void settleWithInsufficientFundsChangesNothing() {
        Account debtor = funded(DEBTOR, "5.00");
        Account creditor = funded(CREDITOR, "20.00");
        when(transfers.findById(PAYMENT_ID)).thenReturn(Optional.empty());
        when(accounts.findByIbanForUpdate(DEBTOR)).thenReturn(Optional.of(debtor));
        when(accounts.findByIbanForUpdate(CREDITOR)).thenReturn(Optional.of(creditor));

        assertThatThrownBy(() -> service.settle(request("30.00")))
                .isInstanceOf(LedgerException.InsufficientFunds.class);

        assertThat(debtor.getBalance()).isEqualByComparingTo("5.00");
        assertThat(creditor.getBalance()).isEqualByComparingTo("20.00");
        verify(entries, never()).save(any());
        verify(transfers, never()).save(any());
    }

    @Test
    void settleRejectsSameDebtorAndCreditor() {
        TransferRequest same = new TransferRequest(PAYMENT_ID, DEBTOR, DEBTOR, new BigDecimal("1.00"), null);
        assertThatThrownBy(() -> service.settle(same)).isInstanceOf(LedgerException.InvalidRequest.class);
    }

    @Test
    void settleRejectsMalformedIban() {
        TransferRequest bad = new TransferRequest(PAYMENT_ID, "NOT-AN-IBAN", CREDITOR, new BigDecimal("1.00"), null);
        assertThatThrownBy(() -> service.settle(bad)).isInstanceOf(LedgerException.InvalidRequest.class);
    }

    @Test
    void settleFailsForUnknownAccount() {
        when(transfers.findById(PAYMENT_ID)).thenReturn(Optional.empty());
        when(accounts.findByIbanForUpdate(anyString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.settle(request("1.00")))
                .isInstanceOf(LedgerException.AccountNotFound.class);
    }

    @Test
    void settleIsIdempotentForTheSamePaymentId() {
        Transfer existing = Transfer.settled(PAYMENT_ID, DEBTOR, CREDITOR, new BigDecimal("30.00"), "EUR", "invoice 42");
        when(transfers.findById(PAYMENT_ID)).thenReturn(Optional.of(existing));

        TransferOutcome outcome = service.settle(request("30.00"));

        assertThat(outcome.replayed()).isTrue();
        verify(accounts, never()).findByIbanForUpdate(anyString());
        verify(entries, never()).save(any());
    }

    @Test
    void settleRejectsPaymentIdReusedWithDifferentAmount() {
        Transfer existing = Transfer.settled(PAYMENT_ID, DEBTOR, CREDITOR, new BigDecimal("30.00"), "EUR", "invoice 42");
        when(transfers.findById(PAYMENT_ID)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.settle(request("31.00")))
                .isInstanceOf(LedgerException.IdempotencyConflict.class);
    }

    @Test
    void reverseRestoresBalancesAndMarksTransferReversed() {
        Account debtor = funded(DEBTOR, "70.00");
        Account creditor = funded(CREDITOR, "50.00");
        Transfer transfer = Transfer.settled(PAYMENT_ID, DEBTOR, CREDITOR, new BigDecimal("30.00"), "EUR", "invoice 42");
        when(transfers.findByIdForUpdate(PAYMENT_ID)).thenReturn(Optional.of(transfer));
        when(accounts.findByIbanForUpdate(DEBTOR)).thenReturn(Optional.of(debtor));
        when(accounts.findByIbanForUpdate(CREDITOR)).thenReturn(Optional.of(creditor));

        var response = service.reverse(PAYMENT_ID);

        assertThat(response.status().name()).isEqualTo("REVERSED");
        assertThat(debtor.getBalance()).isEqualByComparingTo("100.00");
        assertThat(creditor.getBalance()).isEqualByComparingTo("20.00");
        verify(entries, times(2)).save(any(LedgerEntry.class));
    }

    @Test
    void reverseTwiceIsANoOp() {
        Transfer transfer = Transfer.settled(PAYMENT_ID, DEBTOR, CREDITOR, new BigDecimal("30.00"), "EUR", null);
        transfer.markReversed();
        when(transfers.findByIdForUpdate(PAYMENT_ID)).thenReturn(Optional.of(transfer));

        var response = service.reverse(PAYMENT_ID);

        assertThat(response.status().name()).isEqualTo("REVERSED");
        verify(accounts, never()).findByIbanForUpdate(anyString());
        verify(entries, never()).save(any());
    }

    @Test
    void reverseUnknownPaymentFails() {
        when(transfers.findByIdForUpdate(PAYMENT_ID)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.reverse(PAYMENT_ID)).isInstanceOf(LedgerException.TransferNotFound.class);
    }
}
