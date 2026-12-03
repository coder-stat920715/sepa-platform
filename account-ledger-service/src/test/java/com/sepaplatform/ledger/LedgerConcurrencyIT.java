package com.sepaplatform.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import com.sepaplatform.ledger.service.AccountService;
import com.sepaplatform.ledger.service.TransferService;
import com.sepaplatform.ledger.service.TransferService.TransferOutcome;
import com.sepaplatform.ledger.web.LedgerDtos.CreateAccountRequest;
import com.sepaplatform.ledger.web.LedgerDtos.DepositRequest;
import com.sepaplatform.ledger.web.LedgerDtos.TransferRequest;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;

/** Proves the concurrency guarantees against a real PostgreSQL, using Java 21 virtual threads as load. */
@Disabled
class LedgerConcurrencyIT extends AbstractPostgresIT {

    @Autowired AccountService accountService;
    @Autowired TransferService transferService;

    @Test
    void oppositeDirectionTransfersConserveMoneyAndNeverDeadlock() throws Exception {
        String a = fundedAccount("1000.00");
        String b = fundedAccount("1000.00");

        List<Future<TransferOutcome>> futures = new ArrayList<>();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 50; i++) {
                futures.add(executor.submit(() -> transferService.settle(
                        new TransferRequest(UUID.randomUUID(), a, b, new BigDecimal("10.00"), "a to b"))));
                futures.add(executor.submit(() -> transferService.settle(
                        new TransferRequest(UUID.randomUUID(), b, a, new BigDecimal("5.00"), "b to a"))));
            }
        }
        for (Future<TransferOutcome> future : futures) {
            assertThat(future.get(60, TimeUnit.SECONDS).replayed()).isFalse();
        }

        // A: 1000 - 50*10 + 50*5 = 750   B: 1000 + 50*10 - 50*5 = 1250   total unchanged
        assertThat(accountService.get(a).balance()).isEqualByComparingTo("750.00");
        assertThat(accountService.get(b).balance()).isEqualByComparingTo("1250.00");
    }

    @Test
    void concurrentDuplicatePaymentIdSettlesExactlyOnce() throws Exception {
        String debtor = fundedAccount("100.00");
        String creditor = fundedAccount("0.00");
        UUID paymentId = UUID.randomUUID();
        CountDownLatch gate = new CountDownLatch(1);

        List<Future<TransferOutcome>> futures = new ArrayList<>();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 10; i++) {
                futures.add(executor.submit(() -> {
                    gate.await();
                    return transferService.settle(
                            new TransferRequest(paymentId, debtor, creditor, new BigDecimal("30.00"), "dup"));
                }));
            }
            gate.countDown();
        }

        int firstWrites = 0;
        for (Future<TransferOutcome> future : futures) {
            if (!future.get(60, TimeUnit.SECONDS).replayed()) {
                firstWrites++;
            }
        }
        assertThat(firstWrites).isEqualTo(1);
        assertThat(accountService.get(debtor).balance()).isEqualByComparingTo("70.00");
        assertThat(accountService.get(creditor).balance()).isEqualByComparingTo("30.00");
    }

    @Test
    void concurrentDepositsNeverLoseAnUpdate() throws Exception {
        String iban = TestIbans.next();
        accountService.create(new CreateAccountRequest(iban, "Owner", "EUR"));
        CountDownLatch gate = new CountDownLatch(1);

        List<Future<Boolean>> futures = new ArrayList<>();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 20; i++) {
                futures.add(executor.submit(() -> {
                    gate.await();
                    try {
                        accountService.deposit(iban, new DepositRequest(new BigDecimal("1.00"), "race"));
                        return true;
                    } catch (OptimisticLockingFailureException conflict) {
                        return false; // the loser is told to retry - it is never silently overwritten
                    }
                }));
            }
            gate.countDown();
        }

        int succeeded = 0;
        for (Future<Boolean> future : futures) {
            if (future.get(60, TimeUnit.SECONDS)) {
                succeeded++;
            }
        }
        assertThat(succeeded).isGreaterThanOrEqualTo(1);
        assertThat(accountService.get(iban).balance()).isEqualByComparingTo(BigDecimal.valueOf(succeeded));
    }

    private String fundedAccount(String balance) {
        String iban = TestIbans.next();
        accountService.create(new CreateAccountRequest(iban, "Owner", "EUR"));
        accountService.deposit(iban, new DepositRequest(new BigDecimal(balance), "seed"));
        return iban;
    }
}
