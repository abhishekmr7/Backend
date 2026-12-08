package com.bank.account.account.dto;

import com.bank.account.ledger.EntryType;
import com.bank.account.ledger.LedgerEntry;

import java.time.Instant;
import java.util.UUID;

public record LedgerEntryResponse(UUID id, UUID accountId, EntryType type, long amountMinor, String reference,
                                  long balanceAfterMinor, Instant createdAt) {

    public static LedgerEntryResponse from(LedgerEntry entry) {
        return new LedgerEntryResponse(entry.getId(), entry.getAccountId(), entry.getType(), entry.getAmountMinor(),
                entry.getReference(), entry.getBalanceAfterMinor(), entry.getCreatedAt());
    }
}
