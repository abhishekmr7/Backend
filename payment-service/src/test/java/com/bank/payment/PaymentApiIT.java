package com.bank.payment;

import com.bank.common.error.ApiException;
import com.bank.common.error.ErrorCode;
import com.bank.payment.client.AccountClient.AccountSummary;
import com.bank.payment.transfer.TransferRepository;
import com.bank.payment.transfer.TransferStatus;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentApiIT extends AbstractIntegrationTest {

    @Autowired
    TransferRepository transfers;

    @Test
    void happyPathTransferAndReadOwnTransfers() {
        UUID customerId = UUID.randomUUID();
        UUID from = UUID.randomUUID();
        UUID to = UUID.randomUUID();
        when(accountClient.getAccount(from)).thenReturn(new AccountSummary(from, customerId, "EUR", 10_000));
        when(accountClient.getAccount(to)).thenReturn(new AccountSummary(to, UUID.randomUUID(), "EUR", 0));

        ResponseEntity<Map> created = call(HttpMethod.POST, "/api/transfers", customer(customerId, "key-" + UUID.randomUUID()),
                Map.of("fromAccountId", from, "toAccountId", to, "amount", 2_500, "currency", "EUR"), Map.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(created.getBody()).containsEntry("status", "COMPLETED").containsEntry("amountMinor", 2_500);
        String transferId = (String) created.getBody().get("id");

        ResponseEntity<Map> fetched = call(HttpMethod.GET, "/api/transfers/" + transferId, customer(customerId, null), null, Map.class);
        assertThat(fetched.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(fetched.getBody()).containsEntry("id", transferId);

        ResponseEntity<Map> list = call(HttpMethod.GET, "/api/transfers", customer(customerId, null), null, Map.class);
        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat((List<?>) list.getBody().get("content")).isNotEmpty();
    }

    @Test
    void insufficientFundsReturns422AndMarksTransferFailed() {
        UUID customerId = UUID.randomUUID();
        UUID from = UUID.randomUUID();
        UUID to = UUID.randomUUID();
        when(accountClient.getAccount(from)).thenReturn(new AccountSummary(from, customerId, "EUR", 100));
        when(accountClient.getAccount(to)).thenReturn(new AccountSummary(to, UUID.randomUUID(), "EUR", 0));
        doThrow(new ApiException(ErrorCode.INSUFFICIENT_FUNDS, "Insufficient funds"))
                .when(accountClient).debit(eq(from), eq(500L), eq("EUR"), anyString());

        String key = "insuff-" + UUID.randomUUID();
        ResponseEntity<Map> response = call(HttpMethod.POST, "/api/transfers", customer(customerId, key),
                Map.of("fromAccountId", from, "toAccountId", to, "amount", 500, "currency", "EUR"), Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(response.getBody()).containsEntry("code", "INSUFFICIENT_FUNDS");
        assertThat(transfers.findByIdempotencyKey(key)).get()
                .extracting(t -> t.getStatus())
                .isEqualTo(TransferStatus.FAILED);
    }

    @Test
    void idempotencySameKeySameBodyReturnsOriginalWithoutMovingMoneyAgain() {
        UUID customerId = UUID.randomUUID();
        UUID from = UUID.randomUUID();
        UUID to = UUID.randomUUID();
        when(accountClient.getAccount(from)).thenReturn(new AccountSummary(from, customerId, "EUR", 5_000));
        when(accountClient.getAccount(to)).thenReturn(new AccountSummary(to, UUID.randomUUID(), "EUR", 0));

        String key = "idem-" + UUID.randomUUID();
        var body = Map.of("fromAccountId", from, "toAccountId", to, "amount", 1_000, "currency", "EUR");
        ResponseEntity<Map> first = call(HttpMethod.POST, "/api/transfers", customer(customerId, key), body, Map.class);
        ResponseEntity<Map> second = call(HttpMethod.POST, "/api/transfers", customer(customerId, key), body, Map.class);

        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(second.getBody().get("id")).isEqualTo(first.getBody().get("id"));
        verify(accountClient, times(1)).debit(eq(from), anyLong(), anyString(), anyString());
    }

    @Test
    @Disabled("BUG-003: see BUGS.md")
    void idempotencySameKeyDifferentBodyReturns409DuplicateRequest() {
        UUID customerId = UUID.randomUUID();
        UUID from = UUID.randomUUID();
        UUID to = UUID.randomUUID();
        when(accountClient.getAccount(from)).thenReturn(new AccountSummary(from, customerId, "EUR", 5_000));
        when(accountClient.getAccount(to)).thenReturn(new AccountSummary(to, UUID.randomUUID(), "EUR", 0));

        String key = "idem-diff-" + UUID.randomUUID();
        call(HttpMethod.POST, "/api/transfers", customer(customerId, key),
                Map.of("fromAccountId", from, "toAccountId", to, "amount", 1_000, "currency", "EUR"), Map.class);
        ResponseEntity<Map> conflict = call(HttpMethod.POST, "/api/transfers", customer(customerId, key),
                Map.of("fromAccountId", from, "toAccountId", to, "amount", 2_000, "currency", "EUR"), Map.class);

        assertThat(conflict.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(conflict.getBody()).containsEntry("code", "DUPLICATE_REQUEST");
    }

    @Test
    @Disabled("BUG-002: see BUGS.md")
    void creditFailureReversesDebitAndEndsAsFailed() {
        UUID customerId = UUID.randomUUID();
        UUID from = UUID.randomUUID();
        UUID to = UUID.randomUUID();
        when(accountClient.getAccount(from)).thenReturn(new AccountSummary(from, customerId, "EUR", 5_000));
        when(accountClient.getAccount(to)).thenReturn(new AccountSummary(to, UUID.randomUUID(), "EUR", 0));
        doThrow(new ApiException(ErrorCode.BAD_GATEWAY, "Downstream failure"))
                .when(accountClient).credit(eq(to), eq(1_000L), eq("EUR"), anyString());

        String key = "comp-" + UUID.randomUUID();
        call(HttpMethod.POST, "/api/transfers", customer(customerId, key),
                Map.of("fromAccountId", from, "toAccountId", to, "amount", 1_000, "currency", "EUR"), Map.class);

        verify(accountClient).credit(eq(from), eq(1_000L), eq("EUR"), anyString());
        assertThat(transfers.findByIdempotencyKey(key)).get()
                .extracting(t -> t.getStatus())
                .isEqualTo(TransferStatus.FAILED);
    }

    @Test
    void customerACannotReadCustomerBsTransfer() {
        UUID customerA = UUID.randomUUID();
        UUID customerB = UUID.randomUUID();
        UUID from = UUID.randomUUID();
        UUID to = UUID.randomUUID();
        when(accountClient.getAccount(from)).thenReturn(new AccountSummary(from, customerB, "EUR", 5_000));
        when(accountClient.getAccount(to)).thenReturn(new AccountSummary(to, UUID.randomUUID(), "EUR", 0));

        ResponseEntity<Map> created = call(HttpMethod.POST, "/api/transfers", customer(customerB, "b-" + UUID.randomUUID()),
                Map.of("fromAccountId", from, "toAccountId", to, "amount", 500, "currency", "EUR"), Map.class);
        String transferId = (String) created.getBody().get("id");

        ResponseEntity<Map> response = call(HttpMethod.GET, "/api/transfers/" + transferId, customer(customerA, null), null, Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).containsEntry("code", "NOT_FOUND");
    }

    @Test
    void missingIdempotencyKeyReturns400ValidationFailed() {
        ResponseEntity<Map> response = call(HttpMethod.POST, "/api/transfers", customer(UUID.randomUUID(), null),
                Map.of("fromAccountId", UUID.randomUUID(), "toAccountId", UUID.randomUUID(), "amount", 100, "currency", "EUR"),
                Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).containsEntry("code", "VALIDATION_FAILED");
    }
}
