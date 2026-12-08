package com.bank.payment.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record PaymentProperties(Jwt jwt, Security security, Accounts accounts) {

    public record Jwt(String secret) {
    }

    public record Security(String serviceToken) {
    }

    public record Accounts(String baseUrl) {
    }
}
