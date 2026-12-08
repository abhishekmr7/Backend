package com.bank.common.error;

import java.time.Instant;

public record ErrorResponse(Instant timestamp, int status, String code, String message, String path) {

    public static ErrorResponse of(ErrorCode code, String message, String path) {
        return new ErrorResponse(Instant.now(), code.status().value(), code.name(), message, path);
    }
}
