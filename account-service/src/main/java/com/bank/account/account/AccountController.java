package com.bank.account.account;

import com.bank.account.account.dto.AccountResponse;
import com.bank.account.account.dto.LedgerEntryResponse;
import com.bank.account.account.dto.OpenAccountRequest;
import com.bank.common.security.CurrentCustomer;
import com.bank.common.web.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@Validated
@RequestMapping("/api/accounts")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Open an account for the authenticated customer")
    public AccountResponse open(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody OpenAccountRequest request) {
        return AccountResponse.from(accountService.open(CurrentCustomer.id(jwt), request.currency()));
    }

    @GetMapping
    @Operation(summary = "List the caller's accounts")
    public List<AccountResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return accountService.list(CurrentCustomer.id(jwt)).stream().map(AccountResponse::from).toList();
    }

    @GetMapping("/{id}")
    @Operation(summary = "One of the caller's accounts")
    public AccountResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return AccountResponse.from(accountService.getAccount(id, CurrentCustomer.id(jwt)));
    }

    @GetMapping("/{id}/ledger")
    @Operation(summary = "Ledger entries of one of the caller's accounts, newest first")
    public PageResponse<LedgerEntryResponse> ledger(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                                    @RequestParam(defaultValue = "0") @Min(0) int page,
                                                    @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return PageResponse.of(accountService.ledger(id, CurrentCustomer.id(jwt), PageRequest.of(page, size)),
                LedgerEntryResponse::from);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Close one of the caller's accounts; the balance must be zero")
    public void close(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        accountService.close(id, CurrentCustomer.id(jwt));
    }
}
