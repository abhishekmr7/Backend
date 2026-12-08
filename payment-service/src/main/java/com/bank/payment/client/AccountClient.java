package com.bank.payment.client;

import com.bank.common.error.ApiException;
import com.bank.common.error.ErrorCode;
import com.bank.common.error.ErrorResponse;
import com.bank.payment.config.PaymentProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

@Component
public class AccountClient {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public AccountClient(RestClient.Builder builder, PaymentProperties properties, ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.restClient = builder
                .baseUrl(properties.accounts().baseUrl())
                .defaultHeader("X-Service-Token", properties.security().serviceToken())
                .build();
    }

    public AccountSummary getAccount(UUID accountId) {
        try {
            return restClient.get()
                    .uri("/internal/accounts/{id}", accountId)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (req, res) -> {
                        throw translateError(res.getStatusCode().value(), res.getBody());
                    })
                    .body(AccountSummary.class);
        } catch (ApiException e) {
            throw e;
        } catch (RestClientException e) {
            throw new ApiException(ErrorCode.BAD_GATEWAY, "Account service unavailable");
        }
    }

    public void debit(UUID accountId, long amount, String currency, String reference) {
        postMovement(accountId, "debit", new MovementBody(amount, currency, reference));
    }

    public void credit(UUID accountId, long amount, String currency, String reference) {
        postMovement(accountId, "credit", new MovementBody(amount, currency, reference));
    }

    private void postMovement(UUID accountId, String action, MovementBody body) {
        try {
            restClient.post()
                    .uri("/internal/accounts/{id}/" + action, accountId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (req, res) -> {
                        throw translateError(res.getStatusCode().value(), res.getBody());
                    })
                    .toBodilessEntity();
        } catch (ApiException e) {
            throw e;
        } catch (RestClientException e) {
            throw new ApiException(ErrorCode.BAD_GATEWAY, "Account service unavailable");
        }
    }

    private ApiException translateError(int status, InputStream body) {
        try {
            ErrorResponse error = objectMapper.readValue(body, ErrorResponse.class);
            if (error != null && error.code() != null) {
                ErrorCode code = ErrorCode.valueOf(error.code());
                return new ApiException(code, error.message());
            }
        } catch (IOException | IllegalArgumentException ignored) {
            // fall through to generic mapping
        }
        return switch (status) {
            case 404 -> ApiException.notFound("Account not found");
            case 400 -> ApiException.validation("Invalid account request");
            default -> new ApiException(ErrorCode.BAD_GATEWAY, "Account service returned HTTP " + status);
        };
    }

    public record AccountSummary(UUID id, UUID customerId, String currency, long balanceMinor) {
    }

    private record MovementBody(long amount, String currency, String reference) {
    }
}
