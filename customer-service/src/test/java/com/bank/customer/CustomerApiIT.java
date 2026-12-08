package com.bank.customer;

import com.bank.customer.auth.AuthController.LoginResponse;
import com.bank.customer.customer.dto.CustomerResponse;
import com.bank.testsupport.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CustomerApiIT extends AbstractIntegrationTest {

    private static String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@example.com";
    }

    private ResponseEntity<CustomerResponse> register(String email, String password) {
        return rest.postForEntity("/api/customers",
                Map.of("email", email, "password", password, "fullName", "Ada Lovelace"),
                CustomerResponse.class);
    }

    private ResponseEntity<LoginResponse> login(String email, String password) {
        return rest.postForEntity("/api/auth/login", Map.of("email", email, "password", password), LoginResponse.class);
    }

    private ResponseEntity<JsonNode> me(String bearer) {
        HttpHeaders headers = new HttpHeaders();
        if (bearer != null) {
            headers.set(HttpHeaders.AUTHORIZATION, bearer);
        }
        return rest.exchange("/api/customers/me", HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
    }

    @Test
    void registerLoginAndReadOwnProfile() {
        String email = uniqueEmail();
        ResponseEntity<CustomerResponse> registered = register(email, "correct-horse-battery");
        assertThat(registered.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(registered.getBody().email()).isEqualTo(email);
        assertThat(registered.getBody().id()).isNotNull();

        ResponseEntity<LoginResponse> login = login(email.toUpperCase(), "correct-horse-battery");
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(login.getBody().accessToken()).isNotBlank();
        assertThat(login.getBody().expiresIn()).isEqualTo(3600);

        ResponseEntity<JsonNode> me = me("Bearer " + login.getBody().accessToken());
        assertThat(me.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(me.getBody().get("id").asText()).isEqualTo(registered.getBody().id().toString());
        assertThat(me.getBody().get("email").asText()).isEqualTo(email);
        assertThat(me.getBody().has("passwordHash")).isFalse();
    }

    @Test
    void duplicateEmailReturns409Conflict() {
        String email = uniqueEmail();
        assertThat(register(email, "password-123").getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JsonNode> second = rest.postForEntity("/api/customers",
                Map.of("email", email, "password", "password-456", "fullName", "Someone Else"), JsonNode.class);
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(second.getBody().get("code").asText()).isEqualTo("CONFLICT");
        assertThat(second.getBody().get("path").asText()).isEqualTo("/api/customers");
        assertThat(second.getBody().has("timestamp")).isTrue();
        assertThat(second.getBody().get("status").asInt()).isEqualTo(409);
        assertThat(second.getBody().has("message")).isTrue();
    }

    @Test
    void invalidRegistrationReturns400ValidationFailed() {
        ResponseEntity<JsonNode> response = rest.postForEntity("/api/customers",
                Map.of("email", "not-an-email", "password", "short", "fullName", ""), JsonNode.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("code").asText()).isEqualTo("VALIDATION_FAILED");
    }

    @Test
    void wrongPasswordReturns401Unauthorized() {
        String email = uniqueEmail();
        register(email, "password-123");

        ResponseEntity<JsonNode> response = rest.postForEntity("/api/auth/login",
                Map.of("email", email, "password", "wrong-password"), JsonNode.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody().get("code").asText()).isEqualTo("UNAUTHORIZED");
    }

    @Test
    void meWithoutTokenReturns401Unauthorized() {
        ResponseEntity<JsonNode> response = me(null);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody().get("code").asText()).isEqualTo("UNAUTHORIZED");
    }

    @Test
    void meWithForgedTokenReturns401Unauthorized() {
        ResponseEntity<JsonNode> response = me("Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ4In0.invalid-signature");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void customerASeesOnlyTheirOwnProfile() {
        String emailA = uniqueEmail();
        String emailB = uniqueEmail();
        register(emailA, "password-aaa");
        UUID idB = register(emailB, "password-bbb").getBody().id();
        String tokenA = login(emailA, "password-aaa").getBody().accessToken();

        ResponseEntity<JsonNode> me = me("Bearer " + tokenA);
        assertThat(me.getBody().get("email").asText()).isEqualTo(emailA);
        assertThat(me.getBody().get("id").asText()).isNotEqualTo(idB.toString());
    }

    @Test
    void tokenForUnknownCustomerReturns404() {
        ResponseEntity<JsonNode> response = me(TestTokens.bearer(UUID.randomUUID()));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody().get("code").asText()).isEqualTo("NOT_FOUND");
    }
}
