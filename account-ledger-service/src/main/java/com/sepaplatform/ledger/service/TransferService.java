package com.sepaplatform.ledger.service;

import com.sepaplatform.ledger.domain.Account;
import com.sepaplatform.ledger.domain.EntryType;
import com.sepaplatform.ledger.domain.LedgerEntry;
import com.sepaplatform.ledger.domain.Transfer;
import com.sepaplatform.ledger.domain.TransferStatus;
import com.sepaplatform.ledger.exception.LedgerException;
import com.sepaplatform.ledger.repository.AccountRepository;
import com.sepaplatform.ledger.repository.LedgerEntryRepository;
import com.sepaplatform.ledger.repository.TransferRepository;
import com.sepaplatform.ledger.validation.Ibans;
import com.sepaplatform.ledger.web.LedgerDtos.TransferRequest;
import com.sepaplatform.ledger.web.LedgerDtos.TransferResponse;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Double-entry settlement between two accounts.
 *
 * <ul>
 *   <li><b>Pessimistic locking</b> (SELECT ... FOR UPDATE): transfers hit hot accounts, so we serialise them
 *       instead of failing and retrying under load.</li>
 *   <li><b>Deadlock avoidance</b>: both rows are always locked in ascending IBAN order, so A-&gt;B and B-&gt;A
 *       can never wait on each other.</li>
 *   <li><b>Idempotency</b>: keyed by paymentId. Re-checked after the locks are held, so concurrent duplicates
 *       settle exactly once and the rest receive the original result.</li>
 *   <li><b>Atomicity</b>: balances, both ledger entries and the transfer record commit or roll back together.</li>
 * </ul>
 */
@Service
public class TransferService {

    private static final Logger log = LoggerFactory.getLogger(TransferService.class);

    /** @param replayed true when the paymentId had already been settled and the stored result is returned */
    public record TransferOutcome(TransferResponse transfer, boolean replayed) {
    }

    private final AccountRepository accounts;
    private final LedgerEntryRepository entries;
    private final TransferRepository transfers;

    public TransferService(AccountRepository accounts, LedgerEntryRepository entries, TransferRepository transfers) {
        this.accounts = accounts;
        this.entries = entries;
        this.transfers = transfers;
    }

    @Transactional
    public TransferOutcome settle(TransferRequest request) {
        String debtorIban = Ibans.requireValid(request.debtorIban());
        String creditorIban = Ibans.requireValid(request.creditorIban());
        if (debtorIban.equals(creditorIban)) {
            throw new LedgerException.InvalidRequest("Debtor and creditor accounts must differ");
        }

        // fast path: already settled, no locks needed
        Optional<TransferOutcome> replay = findReplay(request, debtorIban, creditorIban);
        if (replay.isPresent()) {
            return replay.get();
        }

        Map<String, Account> locked = lockInIbanOrder(debtorIban, creditorIban);

        // a concurrent duplicate may have committed while we waited for the locks
        replay = findReplay(request, debtorIban, creditorIban);
        if (replay.isPresent()) {
            return replay.get();
        }

        Account debtor = locked.get(debtorIban);
        Account creditor = locked.get(creditorIban);
        if (!debtor.getCurrency().equals(creditor.getCurrency())) {
            throw new LedgerException.InvalidRequest("Cross-currency transfers are not supported");
        }

        debtor.debit(request.amount());
        creditor.credit(request.amount());

        UUID paymentId = request.paymentId();
        entries.save(LedgerEntry.of(debtor.getId(), paymentId, EntryType.DEBIT,
                request.amount(), debtor.getBalance(), request.reference()));
        entries.save(LedgerEntry.of(creditor.getId(), paymentId, EntryType.CREDIT,
                request.amount(), creditor.getBalance(), request.reference()));

        Transfer transfer = Transfer.settled(paymentId, debtorIban, creditorIban,
                request.amount(), debtor.getCurrency(), request.reference());
        transfers.save(transfer);

        log.info("Settled payment {} {} {} -> {}", paymentId, request.amount(),
                Ibans.mask(debtorIban), Ibans.mask(creditorIban));
        return new TransferOutcome(TransferResponse.from(transfer), false);
    }

    /** Saga compensation: undo a settled transfer. Idempotent - reversing twice returns the same result. */
    @Transactional
    public TransferResponse reverse(UUID paymentId) {
        Transfer transfer = transfers.findByIdForUpdate(paymentId)
                .orElseThrow(() -> new LedgerException.TransferNotFound(paymentId));
        if (transfer.getStatus() == TransferStatus.REVERSED) {
            return TransferResponse.from(transfer);
        }

        Map<String, Account> locked = lockInIbanOrder(transfer.getDebtorIban(), transfer.getCreditorIban());
        Account debtor = locked.get(transfer.getDebtorIban());
        Account creditor = locked.get(transfer.getCreditorIban());
        String reference = "Reversal of " + paymentId;

        creditor.debit(transfer.getAmount());
        debtor.credit(transfer.getAmount());
        entries.save(LedgerEntry.of(creditor.getId(), paymentId, EntryType.REVERSAL_DEBIT,
                transfer.getAmount(), creditor.getBalance(), reference));
        entries.save(LedgerEntry.of(debtor.getId(), paymentId, EntryType.REVERSAL_CREDIT,
                transfer.getAmount(), debtor.getBalance(), reference));
        transfer.markReversed();

        log.info("Reversed payment {}", paymentId);
        return TransferResponse.from(transfer);
    }

    @Transactional(readOnly = true)
    public TransferResponse get(UUID paymentId) {
        return transfers.findById(paymentId)
                .map(TransferResponse::from)
                .orElseThrow(() -> new LedgerException.TransferNotFound(paymentId));
    }

    private Optional<TransferOutcome> findReplay(TransferRequest request, String debtorIban, String creditorIban) {
        return transfers.findById(request.paymentId()).map(existing -> {
            boolean sameDetails = existing.getDebtorIban().equals(debtorIban)
                    && existing.getCreditorIban().equals(creditorIban)
                    && existing.getAmount().compareTo(request.amount()) == 0;
            if (!sameDetails) {
                throw new LedgerException.IdempotencyConflict(request.paymentId());
            }
            return new TransferOutcome(TransferResponse.from(existing), true);
        });
    }

    private Map<String, Account> lockInIbanOrder(String... ibans) {
        Map<String, Account> result = new LinkedHashMap<>();
        for (String iban : new TreeSet<>(Arrays.asList(ibans))) {
            Account account = accounts.findByIbanForUpdate(iban)
                    .orElseThrow(() -> new LedgerException.AccountNotFound(iban));
            result.put(iban, account);
        }
        return result;
    }
}
