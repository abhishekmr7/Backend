package com.bank.account.account;

import com.bank.account.account.dto.AccountResponse;
import com.bank.account.account.dto.LedgerEntryResponse;
import com.bank.account.account.dto.MoneyMovementRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Service-to-service API. Protected by the X-Service-Token header, never by customer JWTs. */
@RestController
@RequestMapping("/internal/accounts")
@SecurityRequirement(name = "serviceToken")
public class InternalAccountController {

    private final AccountService accountService;

    public InternalAccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping("/{id}")
    @Operation(summary = "Look up an account (owner, currency, balance)")
    public AccountResponse get(@PathVariable UUID id) {
        return AccountResponse.from(accountService.getInternal(id));
    }

    @PostMapping("/{id}/debit")
    @Operation(summary = "Debit an account and append a DEBIT ledger entry")
    public LedgerEntryResponse debit(@PathVariable UUID id, @Valid @RequestBody MoneyMovementRequest request) {
        return LedgerEntryResponse.from(accountService.debit(id, request));
    }

    @PostMapping("/{id}/credit")
    @Operation(summary = "Credit an account and append a CREDIT ledger entry")
    public LedgerEntryResponse credit(@PathVariable UUID id, @Valid @RequestBody MoneyMovementRequest request) {
        return LedgerEntryResponse.from(accountService.credit(id, request));
    }
}
