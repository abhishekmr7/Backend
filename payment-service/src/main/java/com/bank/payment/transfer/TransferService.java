package com.bank.payment.transfer;

import com.bank.common.error.ApiException;
import com.bank.common.error.ErrorCode;
import com.bank.payment.client.AccountClient;
import com.bank.payment.client.AccountClient.AccountSummary;
import com.bank.payment.transfer.dto.CreateTransferRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

@Service
public class TransferService {

    private final TransferRepository transfers;
    private final AccountClient accountClient;

    public TransferService(TransferRepository transfers, AccountClient accountClient) {
        this.transfers = transfers;
        this.accountClient = accountClient;
    }

    public Transfer create(UUID customerId, String idempotencyKey, CreateTransferRequest request) {
        if (request.amount() == 0) {
            throw ApiException.validation("amount: must be greater than zero");
        }

        String requestHash = hashRequest(request);
        Optional<Transfer> existing = transfers.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            Transfer previous = existing.get();
            if (!previous.getCustomerId().equals(customerId)) {
                throw new ApiException(ErrorCode.DUPLICATE_REQUEST, "Idempotency-Key already used");
            }
            return previous;
        }

        AccountSummary from = accountClient.getAccount(request.fromAccountId());
        if (!from.customerId().equals(customerId)) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Source account does not belong to caller");
        }
        AccountSummary to = accountClient.getAccount(request.toAccountId());
        if (!from.currency().equals(request.currency()) || !to.currency().equals(request.currency())) {
            throw new ApiException(ErrorCode.CURRENCY_MISMATCH, "Account currency does not match transfer currency");
        }

        Transfer transfer = transfers.saveAndFlush(new Transfer(
                customerId,
                request.fromAccountId(),
                request.toAccountId(),
                request.amount(),
                request.currency(),
                idempotencyKey,
                requestHash));

        String reference = "transfer:" + transfer.getId();
        try {
            accountClient.debit(request.fromAccountId(), request.amount(), request.currency(), reference);
        } catch (RuntimeException e) {
            transfer.markFailed();
            transfers.save(transfer);
            throw e;
        }

        accountClient.credit(request.toAccountId(), request.amount(), request.currency(), reference);

        transfer.markCompleted();
        return transfers.save(transfer);
    }

    @Transactional(readOnly = true)
    public Transfer get(UUID id, UUID customerId) {
        return transfers.findByIdAndCustomerId(id, customerId)
                .orElseThrow(() -> ApiException.notFound("Transfer not found"));
    }

    @Transactional(readOnly = true)
    public Page<Transfer> list(UUID customerId, Pageable pageable) {
        return transfers.findByCustomerIdOrderByCreatedAtDescIdDesc(customerId, pageable);
    }

    static String hashRequest(CreateTransferRequest request) {
        String canonical = request.fromAccountId() + "|" + request.toAccountId() + "|"
                + request.amount() + "|" + request.currency();
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
