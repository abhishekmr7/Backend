package com.bank.account.account.dto;

import com.bank.account.account.Account;

import java.time.Instant;
import java.util.UUID;

public record AccountResponse(UUID id, UUID customerId, String currency, long balanceMinor, Instant createdAt) {

    public static AccountResponse from(Account account) {
        return new AccountResponse(account.getId(), account.getCustomerId(), account.getCurrency(),
                account.getBalanceMinor(), account.getCreatedAt());
    }
}
