package com.bank.account;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountApiIT extends AbstractIntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void openListAndReadOwnAccount() {
        UUID customerId = UUID.randomUUID();

        ResponseEntity<Map> opened = call(HttpMethod.POST, "/api/accounts", customer(customerId),
                Map.of("currency", "EUR"), Map.class);
        assertThat(opened.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(opened.getBody()).containsEntry("currency", "EUR").containsEntry("balanceMinor", 0)
                .containsEntry("customerId", customerId.toString());
        UUID accountId = UUID.fromString((String) opened.getBody().get("id"));
        openAccount(customerId, "USD");

        ResponseEntity<List> list = call(HttpMethod.GET, "/api/accounts", customer(customerId), null, List.class);
        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(list.getBody()).hasSize(2);

        ResponseEntity<Map> one = call(HttpMethod.GET, "/api/accounts/" + accountId, customer(customerId), null, Map.class);
        assertThat(one.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(one.getBody()).containsEntry("id", accountId.toString());
    }

    @Test
    void openAccountRejectsInvalidCurrency() {
        ResponseEntity<Map> notIso = call(HttpMethod.POST, "/api/accounts", customer(UUID.randomUUID()),
                Map.of("currency", "ABC"), Map.class);
        assertThat(notIso.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(notIso.getBody()).containsEntry("code", "VALIDATION_FAILED");

        ResponseEntity<Map> lowercase = call(HttpMethod.POST, "/api/accounts", customer(UUID.randomUUID()),
                Map.of("currency", "eur"), Map.class);
        assertThat(lowercase.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void creditAndDebitUpdateBalanceAndAppendLedgerEntries() {
        UUID customerId = UUID.randomUUID();
        UUID accountId = openAccount(customerId, "EUR");

        ResponseEntity<Map> credited = credit(accountId, 10_000, "EUR");
        assertThat(credited.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(credited.getBody()).containsEntry("type", "CREDIT").containsEntry("balanceAfterMinor", 10_000);

        ResponseEntity<Map> debited = debit(accountId, 2_500, "EUR");
        assertThat(debited.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(debited.getBody()).containsEntry("type", "DEBIT").containsEntry("amountMinor", 2_500)
                .containsEntry("balanceAfterMinor", 7_500);

        assertThat(balanceOf(customerId, accountId)).isEqualTo(7_500);

        ResponseEntity<Map> ledger = call(HttpMethod.GET, "/api/accounts/" + accountId + "/ledger",
                customer(customerId), null, Map.class);
        assertThat(ledger.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<Map<String, Object>> entries = (List<Map<String, Object>>) ledger.getBody().get("content");
        assertThat(entries).extracting(e -> e.get("type")).containsExactly("DEBIT", "CREDIT");
        assertThat(ledger.getBody()).containsEntry("totalElements", 2);
    }

    @Test
    @Disabled("BUG-001: see BUGS.md")
    void debitAboveBalanceReturns422InsufficientFundsAndKeepsBalance() {
        UUID customerId = UUID.randomUUID();
        UUID accountId = openAccount(customerId, "EUR");
        credit(accountId, 1_000, "EUR");

        ResponseEntity<Map> response = debit(accountId, 1_001, "EUR");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(response.getBody()).containsEntry("code", "INSUFFICIENT_FUNDS");
        assertThat(balanceOf(customerId, accountId)).isEqualTo(1_000);
        Integer debits = jdbc.queryForObject(
                "select count(*) from ledger_entries where account_id = ? and type = 'DEBIT'", Integer.class, accountId);
        assertThat(debits).isZero();
    }

    @Test
    void debitInWrongCurrencyReturns422CurrencyMismatch() {
        UUID customerId = UUID.randomUUID();
        UUID accountId = openAccount(customerId, "EUR");
        credit(accountId, 1_000, "EUR");

        ResponseEntity<Map> debit = debit(accountId, 100, "USD");
        assertThat(debit.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(debit.getBody()).containsEntry("code", "CURRENCY_MISMATCH");

        ResponseEntity<Map> credit = credit(accountId, 100, "GBP");
        assertThat(credit.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(credit.getBody()).containsEntry("code", "CURRENCY_MISMATCH");
        assertThat(balanceOf(customerId, accountId)).isEqualTo(1_000);
    }

    @Test
    void debitUnknownAccountReturns404() {
        ResponseEntity<Map> response = debit(UUID.randomUUID(), 100, "EUR");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).containsEntry("code", "NOT_FOUND");
    }

    @Test
    @Disabled("BUG-006: see BUGS.md")
    void customerACannotReadCustomerBsAccount() {
        UUID customerA = UUID.randomUUID();
        UUID customerB = UUID.randomUUID();
        UUID accountOfB = openAccount(customerB, "EUR");

        ResponseEntity<Map> response = call(HttpMethod.GET, "/api/accounts/" + accountOfB, customer(customerA), null, Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).containsEntry("code", "NOT_FOUND");
    }

    @Test
    void customerACannotReadOrCloseCustomerBsLedgerOrAccount() {
        UUID customerA = UUID.randomUUID();
        UUID customerB = UUID.randomUUID();
        UUID accountOfB = openAccount(customerB, "EUR");

        ResponseEntity<Map> ledger = call(HttpMethod.GET, "/api/accounts/" + accountOfB + "/ledger",
                customer(customerA), null, Map.class);
        assertThat(ledger.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<Map> delete = call(HttpMethod.DELETE, "/api/accounts/" + accountOfB, customer(customerA), null, Map.class);
        assertThat(delete.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<List> listOfA = call(HttpMethod.GET, "/api/accounts", customer(customerA), null, List.class);
        assertThat(listOfA.getBody()).isEmpty();
        assertThat(balanceOf(customerB, accountOfB)).isZero();
    }

    @Test
    void closeAccountWithZeroBalance() {
        UUID customerId = UUID.randomUUID();
        UUID accountId = openAccount(customerId, "EUR");

        ResponseEntity<Void> delete = call(HttpMethod.DELETE, "/api/accounts/" + accountId, customer(customerId), null, Void.class);
        assertThat(delete.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<Map> after = call(HttpMethod.GET, "/api/accounts/" + accountId, customer(customerId), null, Map.class);
        assertThat(after.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @Disabled("BUG-008: see BUGS.md")
    void closeAccountWithNonZeroBalanceReturns409AndKeepsAccount() {
        UUID customerId = UUID.randomUUID();
        UUID accountId = openAccount(customerId, "EUR");
        credit(accountId, 500, "EUR");

        ResponseEntity<Map> delete = call(HttpMethod.DELETE, "/api/accounts/" + accountId, customer(customerId), null, Map.class);

        assertThat(delete.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(delete.getBody()).containsEntry("code", "CONFLICT");
        assertThat(balanceOf(customerId, accountId)).isEqualTo(500);
    }

    @Test
    void ledgerIsPaginatedNewestFirst() {
        UUID customerId = UUID.randomUUID();
        UUID accountId = openAccount(customerId, "EUR");
        credit(accountId, 100, "EUR");
        credit(accountId, 200, "EUR");
        credit(accountId, 300, "EUR");

        ResponseEntity<Map> page0 = call(HttpMethod.GET, "/api/accounts/" + accountId + "/ledger?page=0&size=2",
                customer(customerId), null, Map.class);
        assertThat(page0.getBody()).containsEntry("totalElements", 3).containsEntry("totalPages", 2)
                .containsEntry("size", 2).containsEntry("page", 0);
        List<Map<String, Object>> content = (List<Map<String, Object>>) page0.getBody().get("content");
        assertThat(content).extracting(e -> e.get("balanceAfterMinor")).containsExactly(600, 300);

        ResponseEntity<Map> page1 = call(HttpMethod.GET, "/api/accounts/" + accountId + "/ledger?page=1&size=2",
                customer(customerId), null, Map.class);
        assertThat((List<?>) page1.getBody().get("content")).hasSize(1);

        ResponseEntity<Map> tooBig = call(HttpMethod.GET, "/api/accounts/" + accountId + "/ledger?size=1000",
                customer(customerId), null, Map.class);
        assertThat(tooBig.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void ledgerIsAppendOnlyAtTheDatabaseLevel() {
        UUID accountId = openAccount(UUID.randomUUID(), "EUR");
        credit(accountId, 100, "EUR");

        assertThatThrownBy(() -> jdbc.update("update ledger_entries set amount_minor = 1 where account_id = ?", accountId))
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("delete from ledger_entries where account_id = ?", accountId))
                .hasMessageContaining("append-only");
    }

    @Test
    void publicApiRequiresJwt() {
        ResponseEntity<Map> response = call(HttpMethod.GET, "/api/accounts", new org.springframework.http.HttpHeaders(), null, Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody()).containsEntry("code", "UNAUTHORIZED").containsEntry("path", "/api/accounts");
    }

    @Test
    void internalApiRejectsCustomerJwtAndMissingOrWrongServiceToken() {
        UUID customerId = UUID.randomUUID();
        UUID accountId = openAccount(customerId, "EUR");
        Map<String, Object> body = Map.of("amount", 100, "currency", "EUR", "reference", "x");
        String path = "/internal/accounts/" + accountId + "/credit";

        ResponseEntity<Map> withJwt = call(HttpMethod.POST, path, customer(customerId), body, Map.class);
        assertThat(withJwt.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(withJwt.getBody()).containsEntry("code", "UNAUTHORIZED");

        ResponseEntity<Map> withoutToken = call(HttpMethod.POST, path, new org.springframework.http.HttpHeaders(), body, Map.class);
        assertThat(withoutToken.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        org.springframework.http.HttpHeaders wrong = new org.springframework.http.HttpHeaders();
        wrong.set("X-Service-Token", "not-the-token");
        ResponseEntity<Map> withWrongToken = call(HttpMethod.POST, path, wrong, body, Map.class);
        assertThat(withWrongToken.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        assertThat(balanceOf(customerId, accountId)).isZero();
    }

    @Test
    void internalLookupReturnsOwnerAndCurrency() {
        UUID customerId = UUID.randomUUID();
        UUID accountId = openAccount(customerId, "GBP");

        ResponseEntity<Map> response = call(HttpMethod.GET, "/internal/accounts/" + accountId, service(), null, Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("customerId", customerId.toString()).containsEntry("currency", "GBP");
    }

    @Test
    void invalidMoneyMovementBodyReturns400() {
        UUID accountId = openAccount(UUID.randomUUID(), "EUR");
        ResponseEntity<Map> response = call(HttpMethod.POST, "/internal/accounts/" + accountId + "/credit", service(),
                Map.of("currency", "EUR"), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).containsEntry("code", "VALIDATION_FAILED");
    }
}
