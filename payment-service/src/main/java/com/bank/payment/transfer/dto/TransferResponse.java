package com.bank.payment.transfer.dto;

import com.bank.payment.transfer.Transfer;
import com.bank.payment.transfer.TransferStatus;

import java.time.Instant;
import java.util.UUID;

public record TransferResponse(UUID id, UUID fromAccountId, UUID toAccountId, long amountMinor, String currency,
                               TransferStatus status, Instant createdAt) {

    public static TransferResponse from(Transfer transfer) {
        return new TransferResponse(transfer.getId(), transfer.getFromAccountId(), transfer.getToAccountId(),
                transfer.getAmountMinor(), transfer.getCurrency(), transfer.getStatus(), transfer.getCreatedAt());
    }
}
