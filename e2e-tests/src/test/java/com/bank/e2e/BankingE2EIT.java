package com.bank.e2e;

import com.bank.account.AccountServiceApplication;
import com.bank.customer.CustomerServiceApplication;
import com.bank.payment.PaymentServiceApplication;
import com.bank.testsupport.TestPostgres;
import com.bank.testsupport.TestTokens;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class BankingE2EIT {

    private static ConfigurableApplicationContext customerCtx;
    private static ConfigurableApplicationContext accountCtx;
    private static ConfigurableApplicationContext paymentCtx;

    private static RestClient customerClient;
    private static RestClient accountClient;
    private static RestClient paymentClient;

    @BeforeAll
    static void startServices() {
        var customerDb = TestPostgres.database("customer_e2e");
        var accountDb = TestPostgres.database("account_e2e");
        var paymentDb = TestPostgres.database("payment_e2e");

        customerCtx = new SpringApplicationBuilder(CustomerServiceApplication.class)
                .run(
                        "--spring.application.name=customer-service",
                        "--spring.flyway.locations=classpath:db/migration/customer",
                        "--server.port=0",
                        "--spring.datasource.url=" + customerDb.jdbcUrl(),
                        "--spring.datasource.username=" + customerDb.username(),
                        "--spring.datasource.password=" + customerDb.password(),
                        "--app.jwt.secret=" + TestTokens.JWT_SECRET
                );

        accountCtx = new SpringApplicationBuilder(AccountServiceApplication.class)
                .run(
                        "--spring.application.name=account-service",
                        "--spring.flyway.locations=classpath:db/migration/account",
                        "--server.port=0",
                        "--spring.datasource.url=" + accountDb.jdbcUrl(),
                        "--spring.datasource.username=" + accountDb.username(),
                        "--spring.datasource.password=" + accountDb.password(),
                        "--app.jwt.secret=" + TestTokens.JWT_SECRET,
                        "--app.security.service-token=" + TestTokens.SERVICE_TOKEN
                );

        int accountPort = accountCtx.getEnvironment().getProperty("local.server.port", Integer.class);
        String accountBaseUrl = "http://localhost:" + accountPort;

        paymentCtx = new SpringApplicationBuilder(PaymentServiceApplication.class)
                .run(
                        "--spring.application.name=payment-service",
                        "--spring.flyway.locations=classpath:db/migration/payment",
                        "--server.port=0",
                        "--spring.datasource.url=" + paymentDb.jdbcUrl(),
                        "--spring.datasource.username=" + paymentDb.username(),
                        "--spring.datasource.password=" + paymentDb.password(),
                        "--app.jwt.secret=" + TestTokens.JWT_SECRET,
                        "--app.security.service-token=" + TestTokens.SERVICE_TOKEN,
                        "--app.accounts.base-url=" + accountBaseUrl
                );

        int customerPort = customerCtx.getEnvironment().getProperty("local.server.port", Integer.class);
        int paymentPort = paymentCtx.getEnvironment().getProperty("local.server.port", Integer.class);

        customerClient = RestClient.create("http://localhost:" + customerPort);
        accountClient = RestClient.create(accountBaseUrl);
        paymentClient = RestClient.create("http://localhost:" + paymentPort);
    }

    @AfterAll
    static void stopServices() {
        if (paymentCtx != null) {
            paymentCtx.close();
        }
        if (accountCtx != null) {
            accountCtx.close();
        }
        if (customerCtx != null) {
            customerCtx.close();
        }
    }

    @Test
    void registerOpenAccountsFundTransferAndVerifyBalancesAndLedgers() {
        String email = "e2e-" + UUID.randomUUID() + "@example.com";
        Map customer = customerClient.post()
                .uri("/api/customers")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", email, "password", "e2e-password-123", "fullName", "Grace Hopper"))
                .retrieve()
                .body(Map.class);
        assertThat(customer.get("email")).isEqualTo(email);

        Map login = customerClient.post()
                .uri("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", email, "password", "e2e-password-123"))
                .retrieve()
                .body(Map.class);
        String bearer = "Bearer " + login.get("accessToken");

        Map account1 = accountClient.post()
                .uri("/api/accounts")
                .header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("currency", "EUR"))
                .retrieve()
                .body(Map.class);
        Map account2 = accountClient.post()
                .uri("/api/accounts")
                .header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("currency", "EUR"))
                .retrieve()
                .body(Map.class);
        String id1 = (String) account1.get("id");
        String id2 = (String) account2.get("id");

        accountClient.post()
                .uri("/internal/accounts/{id}/credit", id1)
                .header("X-Service-Token", TestTokens.SERVICE_TOKEN)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("amount", 10_000, "currency", "EUR", "reference", "initial-deposit"))
                .retrieve()
                .toBodilessEntity();

        Map transfer = paymentClient.post()
                .uri("/api/transfers")
                .header(HttpHeaders.AUTHORIZATION, bearer)
                .header("Idempotency-Key", "e2e-" + UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("fromAccountId", id1, "toAccountId", id2, "amount", 3_500, "currency", "EUR"))
                .retrieve()
                .body(Map.class);
        assertThat(transfer.get("status")).isEqualTo("COMPLETED");
        String transferId = (String) transfer.get("id");

        Map after1 = accountClient.get()
                .uri("/api/accounts/{id}", id1)
                .header(HttpHeaders.AUTHORIZATION, bearer)
                .retrieve()
                .body(Map.class);
        Map after2 = accountClient.get()
                .uri("/api/accounts/{id}", id2)
                .header(HttpHeaders.AUTHORIZATION, bearer)
                .retrieve()
                .body(Map.class);
        assertThat(((Number) after1.get("balanceMinor")).longValue()).isEqualTo(6_500);
        assertThat(((Number) after2.get("balanceMinor")).longValue()).isEqualTo(3_500);

        Map ledger1 = accountClient.get()
                .uri("/api/accounts/{id}/ledger", id1)
                .header(HttpHeaders.AUTHORIZATION, bearer)
                .retrieve()
                .body(Map.class);
        List<Map<String, Object>> entries1 = (List<Map<String, Object>>) ledger1.get("content");
        assertThat(entries1).hasSize(2);
        assertThat(entries1.get(0)).containsEntry("type", "DEBIT").containsEntry("amountMinor", 3_500)
                .containsEntry("balanceAfterMinor", 6_500).containsEntry("reference", "transfer:" + transferId);
        assertThat(entries1.get(1)).containsEntry("type", "CREDIT").containsEntry("amountMinor", 10_000)
                .containsEntry("balanceAfterMinor", 10_000);

        Map ledger2 = accountClient.get()
                .uri("/api/accounts/{id}/ledger", id2)
                .header(HttpHeaders.AUTHORIZATION, bearer)
                .retrieve()
                .body(Map.class);
        List<Map<String, Object>> entries2 = (List<Map<String, Object>>) ledger2.get("content");
        assertThat(entries2).hasSize(1);
        assertThat(entries2.get(0)).containsEntry("type", "CREDIT").containsEntry("amountMinor", 3_500)
                .containsEntry("balanceAfterMinor", 3_500).containsEntry("reference", "transfer:" + transferId);
    }
}
