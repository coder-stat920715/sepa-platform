package com.sepaplatform.ledger.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sepaplatform.ledger.exception.LedgerException;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class AccountTest {

    private static final String IBAN = "NL91ABNA0417164300";

    private Account fundedAccount(String balance) {
        Account account = Account.open(IBAN, "Alice", "EUR");
        account.credit(new BigDecimal(balance));
        return account;
    }

    @Test
    void newAccountIsActiveWithZeroBalance() {
        Account account = Account.open(IBAN, "Alice", "EUR");
        assertThat(account.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(account.getBalance()).isEqualByComparingTo("0.00");
    }

    @Test
    void creditAndDebitAdjustBalance() {
        Account account = fundedAccount("100.00");
        account.debit(new BigDecimal("30.25"));
        assertThat(account.getBalance()).isEqualByComparingTo("69.75");
    }

    @Test
    void debitBeyondBalanceIsRejected() {
        Account account = fundedAccount("10.00");
        assertThatThrownBy(() -> account.debit(new BigDecimal("10.01")))
                .isInstanceOf(LedgerException.InsufficientFunds.class);
        assertThat(account.getBalance()).isEqualByComparingTo("10.00");
    }

    @Test
    void blockedAccountCannotBeDebitedOrCredited() {
        Account account = fundedAccount("10.00");
        account.changeStatus(AccountStatus.BLOCKED);
        assertThatThrownBy(() -> account.debit(BigDecimal.ONE)).isInstanceOf(LedgerException.AccountNotActive.class);
        assertThatThrownBy(() -> account.credit(BigDecimal.ONE)).isInstanceOf(LedgerException.AccountNotActive.class);
    }

    @Test
    void rejectsZeroNegativeAndSubCentAmounts() {
        Account account = fundedAccount("10.00");
        assertThatThrownBy(() -> account.credit(BigDecimal.ZERO)).isInstanceOf(LedgerException.InvalidRequest.class);
        assertThatThrownBy(() -> account.credit(new BigDecimal("-1.00"))).isInstanceOf(LedgerException.InvalidRequest.class);
        assertThatThrownBy(() -> account.credit(new BigDecimal("1.001"))).isInstanceOf(LedgerException.InvalidRequest.class);
    }

    @Test
    void accountWithBalanceCannotBeClosed() {
        Account account = fundedAccount("5.00");
        assertThatThrownBy(() -> account.changeStatus(AccountStatus.CLOSED))
                .isInstanceOf(LedgerException.InvalidRequest.class);
    }

    @Test
    void closedAccountCannotBeReopened() {
        Account account = Account.open(IBAN, "Alice", "EUR");
        account.changeStatus(AccountStatus.CLOSED);
        assertThatThrownBy(() -> account.changeStatus(AccountStatus.ACTIVE))
                .isInstanceOf(LedgerException.InvalidRequest.class);
    }
}
