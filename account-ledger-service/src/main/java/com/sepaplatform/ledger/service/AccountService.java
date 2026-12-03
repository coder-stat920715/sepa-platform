package com.sepaplatform.ledger.service;

import com.sepaplatform.ledger.domain.Account;
import com.sepaplatform.ledger.domain.EntryType;
import com.sepaplatform.ledger.domain.LedgerEntry;
import com.sepaplatform.ledger.exception.LedgerException;
import com.sepaplatform.ledger.repository.AccountRepository;
import com.sepaplatform.ledger.repository.LedgerEntryRepository;
import com.sepaplatform.ledger.validation.Ibans;
import com.sepaplatform.ledger.web.LedgerDtos.AccountResponse;
import com.sepaplatform.ledger.web.LedgerDtos.CreateAccountRequest;
import com.sepaplatform.ledger.web.LedgerDtos.DepositRequest;
import com.sepaplatform.ledger.web.LedgerDtos.LedgerEntryResponse;
import com.sepaplatform.ledger.web.LedgerDtos.PageResponse;
import com.sepaplatform.ledger.web.LedgerDtos.StatusUpdateRequest;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Account lifecycle and deposits. These operations use <b>optimistic locking</b> ({@code @Version}):
 * contention on a single account is rare, so we avoid holding DB locks and instead reject the loser of a
 * race with HTTP 409, letting the client retry against fresh state. Lost updates are impossible.
 */
@Service
public class AccountService {

    private static final Logger log = LoggerFactory.getLogger(AccountService.class);

    private final AccountRepository accounts;
    private final LedgerEntryRepository entries;

    public AccountService(AccountRepository accounts, LedgerEntryRepository entries) {
        this.accounts = accounts;
        this.entries = entries;
    }

    @Transactional
    public AccountResponse create(CreateAccountRequest request) {
        String iban = Ibans.requireValid(request.iban());
        if (accounts.existsByIban(iban)) {
            throw new LedgerException.DuplicateAccount(iban);
        }
        Account saved = accounts.saveAndFlush(Account.open(iban, request.ownerName().trim(), request.currency()));
        log.info("Opened account {}", Ibans.mask(iban));
        return AccountResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public AccountResponse get(String rawIban) {
        return AccountResponse.from(find(rawIban));
    }

    @Transactional
    public AccountResponse deposit(String rawIban, DepositRequest request) {
        Account account = find(rawIban);
        account.credit(request.amount());
        entries.save(LedgerEntry.of(account.getId(), UUID.randomUUID(), EntryType.DEPOSIT,
                request.amount(), account.getBalance(), request.reference()));
        // flush now so a version conflict surfaces here and the response carries the new version
        Account saved = accounts.saveAndFlush(account);
        log.info("Deposited {} {} on {}", request.amount(), saved.getCurrency(), Ibans.mask(saved.getIban()));
        return AccountResponse.from(saved);
    }

    @Transactional
    public AccountResponse updateStatus(String rawIban, StatusUpdateRequest request) {
        Account account = find(rawIban);
        account.changeStatus(request.status());
        Account saved = accounts.saveAndFlush(account);
        log.info("Account {} is now {}", Ibans.mask(saved.getIban()), saved.getStatus());
        return AccountResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public PageResponse<LedgerEntryResponse> statement(String rawIban, Pageable pageable) {
        Account account = find(rawIban);
        // ordering is fixed by the repository method; ignore client-supplied sort properties
        Pageable unsorted = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
        return PageResponse.of(entries.findByAccountIdOrderByCreatedAtDescIdDesc(account.getId(), unsorted),
                LedgerEntryResponse::from);
    }

    private Account find(String rawIban) {
        String iban = Ibans.requireValid(rawIban);
        return accounts.findByIban(iban).orElseThrow(() -> new LedgerException.AccountNotFound(iban));
    }
}
