package com.bank.common.security;

import com.bank.common.error.ApiException;
import com.bank.common.error.ErrorCode;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.UUID;

public final class CurrentCustomer {

    private CurrentCustomer() {
    }

    public static UUID id(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null) {
            throw new ApiException(ErrorCode.UNAUTHORIZED, "Missing customer identity");
        }
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException e) {
            throw new ApiException(ErrorCode.UNAUTHORIZED, "Invalid customer identity");
        }
    }
}
