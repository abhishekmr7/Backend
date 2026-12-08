package com.bank.testsupport;

import com.bank.common.security.JwtSupport;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

import java.time.Instant;
import java.util.UUID;

/** Mints customer JWTs the same way customer-service does, for tests of the other services. */
public final class TestTokens {

    public static final String JWT_SECRET = "test-jwt-secret-0123456789abcdef0123456789abcdef";
    public static final String SERVICE_TOKEN = "test-service-token-0123456789";

    private TestTokens() {
    }

    public static String customerToken(UUID customerId) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("customer-service")
                .subject(customerId.toString())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(3600))
                .claim("email", customerId + "@example.test")
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return JwtSupport.encoder(JWT_SECRET)
                .encode(JwtEncoderParameters.from(header, claims))
                .getTokenValue();
    }

    public static String bearer(UUID customerId) {
        return "Bearer " + customerToken(customerId);
    }
}
