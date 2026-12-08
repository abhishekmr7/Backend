package com.bank.payment.transfer;

import com.bank.common.error.ApiException;
import com.bank.common.error.ErrorCode;
import com.bank.payment.client.AccountClient;
import com.bank.payment.client.AccountClient.AccountSummary;
import com.bank.payment.transfer.dto.CreateTransferRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransferServiceTest {

    @Mock
    TransferRepository repository;

    @Mock
    AccountClient accountClient;

    TransferService service;

    UUID customerId = UUID.randomUUID();
    UUID fromId = UUID.randomUUID();
    UUID toId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new TransferService(repository, accountClient);
    }

    @Test
    void createTransfersSuccessfully() {
        var req = new CreateTransferRequest(fromId, toId, 500L, "EUR");
        when(repository.findByIdempotencyKey("k1")).thenReturn(Optional.empty());
        when(accountClient.getAccount(fromId)).thenReturn(new AccountSummary(fromId, customerId, "EUR", 1_000));
        when(accountClient.getAccount(toId)).thenReturn(new AccountSummary(toId, UUID.randomUUID(), "EUR", 0));
        when(repository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Transfer result = service.create(customerId, "k1", req);

        assertThat(result.getStatus()).isEqualTo(TransferStatus.COMPLETED);
        verify(accountClient).debit(eq(fromId), eq(500L), eq("EUR"), anyString());
        verify(accountClient).credit(eq(toId), eq(500L), eq("EUR"), anyString());
    }

    @Test
    void createRejectsZeroAmount() {
        var req = new CreateTransferRequest(fromId, toId, 0L, "EUR");

        assertThatThrownBy(() -> service.create(customerId, "k1", req))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
    }

    @Test
    @Disabled("BUG-004: see BUGS.md")
    void createRejectsNegativeAmount() {
        var req = new CreateTransferRequest(fromId, toId, -100L, "EUR");

        assertThatThrownBy(() -> service.create(customerId, "k-neg", req))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
    }

    @Test
    @Disabled("BUG-005: see BUGS.md")
    void createRejectsSameAccountTransfer() {
        var req = new CreateTransferRequest(fromId, fromId, 100L, "EUR");

        assertThatThrownBy(() -> service.create(customerId, "k-same", req))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
    }

    @Test
    void createRejectsCurrencyMismatch() {
        var req = new CreateTransferRequest(fromId, toId, 100L, "EUR");
        when(repository.findByIdempotencyKey("k1")).thenReturn(Optional.empty());
        when(accountClient.getAccount(fromId)).thenReturn(new AccountSummary(fromId, customerId, "EUR", 1_000));
        when(accountClient.getAccount(toId)).thenReturn(new AccountSummary(toId, UUID.randomUUID(), "USD", 0));

        assertThatThrownBy(() -> service.create(customerId, "k1", req))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode())
                .isEqualTo(ErrorCode.CURRENCY_MISMATCH);
        verify(accountClient, never()).debit(any(), anyLong(), anyString(), anyString());
    }

    @Test
    void createIdempotencyReturnsExistingWithoutMovingMoney() {
        var req = new CreateTransferRequest(fromId, toId, 500L, "EUR");
        var existing = new Transfer(customerId, fromId, toId, 500L, "EUR", "k1", TransferService.hashRequest(req));
        existing.markCompleted();
        when(repository.findByIdempotencyKey("k1")).thenReturn(Optional.of(existing));

        Transfer result = service.create(customerId, "k1", req);

        assertThat(result).isSameAs(existing);
        verify(accountClient, never()).debit(any(), anyLong(), anyString(), anyString());
        verify(accountClient, never()).credit(any(), anyLong(), anyString(), anyString());
    }

    @Test
    @Disabled("BUG-003: see BUGS.md")
    void createIdempotencyWithDifferentBodyThrowsDuplicateRequest() {
        var first = new CreateTransferRequest(fromId, toId, 500L, "EUR");
        var second = new CreateTransferRequest(fromId, toId, 900L, "EUR");
        var existing = new Transfer(customerId, fromId, toId, 500L, "EUR", "k1", TransferService.hashRequest(first));
        existing.markCompleted();
        when(repository.findByIdempotencyKey("k1")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.create(customerId, "k1", second))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode())
                .isEqualTo(ErrorCode.DUPLICATE_REQUEST);
    }

    @Test
    @Disabled("BUG-002: see BUGS.md")
    void createReversesDebitAndMarksFailedWhenCreditFails() {
        var req = new CreateTransferRequest(fromId, toId, 500L, "EUR");
        Transfer saved = new Transfer(customerId, fromId, toId, 500L, "EUR", "k-comp", TransferService.hashRequest(req));
        when(repository.findByIdempotencyKey("k-comp")).thenReturn(Optional.empty());
        when(accountClient.getAccount(fromId)).thenReturn(new AccountSummary(fromId, customerId, "EUR", 1_000));
        when(accountClient.getAccount(toId)).thenReturn(new AccountSummary(toId, UUID.randomUUID(), "EUR", 0));
        when(repository.saveAndFlush(any())).thenReturn(saved);
        doThrow(new ApiException(ErrorCode.BAD_GATEWAY, "Credit failed"))
                .when(accountClient).credit(eq(toId), eq(500L), eq("EUR"), anyString());

        assertThatThrownBy(() -> service.create(customerId, "k-comp", req))
                .isInstanceOf(ApiException.class);

        verify(accountClient).credit(eq(fromId), eq(500L), eq("EUR"), anyString());
        assertThat(saved.getStatus()).isEqualTo(TransferStatus.FAILED);
    }
}
