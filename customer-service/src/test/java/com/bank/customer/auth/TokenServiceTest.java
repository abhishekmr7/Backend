package com.bank.customer.auth;

import com.bank.common.security.JwtSupport;
import com.bank.customer.config.JwtProperties;
import com.bank.customer.customer.Customer;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TokenServiceTest {

    private static final String SECRET = "unit-test-secret-0123456789abcdef0123456789";

    @Test
    void issuesHs256TokenWithCustomerIdAsSubject() {
        TokenService service = new TokenService(JwtSupport.encoder(SECRET),
                new JwtProperties(SECRET, Duration.ofMinutes(15), "customer-service"));
        Customer customer = new Customer("ada@example.com", "hash", "Ada");

        TokenService.IssuedToken token = service.issue(customer);

        assertThat(token.expiresIn()).isEqualTo(900);
        Jwt decoded = JwtSupport.decoder(SECRET).decode(token.accessToken());
        assertThat(decoded.getSubject()).isEqualTo(customer.getId().toString());
        assertThat(decoded.getClaimAsString("email")).isEqualTo("ada@example.com");
        assertThat(decoded.getHeaders()).containsEntry("alg", "HS256");
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() {
        TokenService service = new TokenService(JwtSupport.encoder(SECRET), new JwtProperties(SECRET, null, null));
        String token = service.issue(new Customer("a@example.com", "hash", "A")).accessToken();

        assertThatThrownBy(() -> JwtSupport.decoder("another-secret-0123456789abcdef0123456789").decode(token))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void expiredTokenIsRejected() {
        Clock past = Clock.fixed(Instant.now().minus(Duration.ofHours(3)), ZoneOffset.UTC);
        TokenService service = new TokenService(JwtSupport.encoder(SECRET),
                new JwtProperties(SECRET, Duration.ofHours(1), null), past);
        String token = service.issue(new Customer("a@example.com", "hash", "A")).accessToken();

        assertThatThrownBy(() -> JwtSupport.decoder(SECRET).decode(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void shortSecretIsRejectedAtStartup() {
        assertThatThrownBy(() -> JwtSupport.secretKey("too-short")).isInstanceOf(IllegalStateException.class);
    }
}
