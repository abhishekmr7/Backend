package com.bank.customer.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(String secret, Duration ttl, String issuer) {

    public JwtProperties {
        if (ttl == null) {
            ttl = Duration.ofHours(1);
        }
        if (issuer == null || issuer.isBlank()) {
            issuer = "customer-service";
        }
    }
}
