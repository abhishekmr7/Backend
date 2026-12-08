package com.bank.account;

import com.bank.testsupport.TestPostgres;
import com.bank.testsupport.TestTokens;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.Map;
import java.util.UUID;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public abstract class AbstractIntegrationTest {

    @Autowired
    protected TestRestTemplate rest;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        TestPostgres.register(registry, "account_it");
        registry.add("app.jwt.secret", () -> TestTokens.JWT_SECRET);
        registry.add("app.security.service-token", () -> TestTokens.SERVICE_TOKEN);
    }

    protected static HttpHeaders customer(UUID customerId) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, TestTokens.bearer(customerId));
        return headers;
    }

    protected static HttpHeaders service() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Service-Token", TestTokens.SERVICE_TOKEN);
        return headers;
    }

    protected <T> ResponseEntity<T> call(HttpMethod method, String path, HttpHeaders headers, Object body, Class<T> type) {
        return rest.exchange(path, method, new HttpEntity<>(body, headers), type);
    }

    protected UUID openAccount(UUID customerId, String currency) {
        ResponseEntity<Map> response = call(HttpMethod.POST, "/api/accounts", customer(customerId),
                Map.of("currency", currency), Map.class);
        return UUID.fromString((String) response.getBody().get("id"));
    }

    protected ResponseEntity<Map> credit(UUID accountId, long amount, String currency) {
        return call(HttpMethod.POST, "/internal/accounts/" + accountId + "/credit", service(),
                Map.of("amount", amount, "currency", currency, "reference", "test-credit-" + UUID.randomUUID()), Map.class);
    }

    protected ResponseEntity<Map> debit(UUID accountId, long amount, String currency) {
        return call(HttpMethod.POST, "/internal/accounts/" + accountId + "/debit", service(),
                Map.of("amount", amount, "currency", currency, "reference", "test-debit-" + UUID.randomUUID()), Map.class);
    }

    protected long balanceOf(UUID customerId, UUID accountId) {
        ResponseEntity<Map> response = call(HttpMethod.GET, "/api/accounts/" + accountId, customer(customerId), null, Map.class);
        return ((Number) response.getBody().get("balanceMinor")).longValue();
    }
}
