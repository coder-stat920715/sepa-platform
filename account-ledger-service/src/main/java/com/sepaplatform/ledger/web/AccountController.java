package com.sepaplatform.ledger.web;

import com.sepaplatform.ledger.service.AccountService;
import com.sepaplatform.ledger.web.LedgerDtos.AccountResponse;
import com.sepaplatform.ledger.web.LedgerDtos.CreateAccountRequest;
import com.sepaplatform.ledger.web.LedgerDtos.DepositRequest;
import com.sepaplatform.ledger.web.LedgerDtos.LedgerEntryResponse;
import com.sepaplatform.ledger.web.LedgerDtos.PageResponse;
import com.sepaplatform.ledger.web.LedgerDtos.StatusUpdateRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

@RestController
@RequestMapping("/api/v1/accounts")
@Tag(name = "Accounts", description = "IBAN accounts, deposits and statements")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @PostMapping
    @Operation(summary = "Open a new account (409 if the IBAN already exists)")
    public ResponseEntity<AccountResponse> create(@Valid @RequestBody CreateAccountRequest request) {
        AccountResponse created = accountService.create(request);
        URI location = UriComponentsBuilder.fromPath("/api/v1/accounts/{iban}").buildAndExpand(created.iban()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping("/{iban}")
    @Operation(summary = "Get an account and its current balance")
    public AccountResponse get(@PathVariable String iban) {
        return accountService.get(iban);
    }

    @PostMapping("/{iban}/deposits")
    @Operation(summary = "Deposit funds (optimistic locking; 409 on concurrent modification)")
    public AccountResponse deposit(@PathVariable String iban, @Valid @RequestBody DepositRequest request) {
        return accountService.deposit(iban, request);
    }

    @PatchMapping("/{iban}/status")
    @Operation(summary = "Block, unblock or close an account")
    public AccountResponse updateStatus(@PathVariable String iban, @Valid @RequestBody StatusUpdateRequest request) {
        return accountService.updateStatus(iban, request);
    }

    @GetMapping("/{iban}/entries")
    @Operation(summary = "Paginated ledger statement, newest first")
    public PageResponse<LedgerEntryResponse> statement(@PathVariable String iban,
                                                       @PageableDefault(size = 20) Pageable pageable) {
        return accountService.statement(iban, pageable);
    }
}
