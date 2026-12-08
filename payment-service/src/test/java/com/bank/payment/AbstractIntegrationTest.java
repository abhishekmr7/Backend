package com.bank.payment;

import com.bank.payment.client.AccountClient;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.UUID;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public abstract class AbstractIntegrationTest {

    @Autowired
    protected TestRestTemplate rest;

    @MockitoBean
    protected AccountClient accountClient;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        TestPostgres.register(registry, "payment_it");
        registry.add("app.jwt.secret", () -> TestTokens.JWT_SECRET);
        registry.add("app.security.service-token", () -> TestTokens.SERVICE_TOKEN);
    }

    protected static HttpHeaders customer(UUID customerId, String idempotencyKey) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, TestTokens.bearer(customerId));
        if (idempotencyKey != null) {
            headers.set("Idempotency-Key", idempotencyKey);
        }
        return headers;
    }

    protected <T> ResponseEntity<T> call(HttpMethod method, String path, HttpHeaders headers, Object body, Class<T> type) {
        return rest.exchange(path, method, new HttpEntity<>(body, headers), type);
    }
}
