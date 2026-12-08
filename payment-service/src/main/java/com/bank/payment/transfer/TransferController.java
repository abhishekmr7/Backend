package com.bank.payment.transfer;

import com.bank.common.security.CurrentCustomer;
import com.bank.common.web.PageResponse;
import com.bank.payment.transfer.dto.CreateTransferRequest;
import com.bank.payment.transfer.dto.TransferResponse;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@Validated
@RequestMapping("/api/transfers")
public class TransferController {

    private final TransferService transferService;

    public TransferController(TransferService transferService) {
        this.transferService = transferService;
    }

    @PostMapping
    @Operation(summary = "Create and execute a transfer")
    public TransferResponse create(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = 128) String idempotencyKey,
            @Valid @RequestBody CreateTransferRequest request) {
        return TransferResponse.from(transferService.create(CurrentCustomer.id(jwt), idempotencyKey, request));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a transfer owned by the caller")
    public TransferResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return TransferResponse.from(transferService.get(id, CurrentCustomer.id(jwt)));
    }

    @GetMapping
    @Operation(summary = "List transfers initiated by the caller")
    public PageResponse<TransferResponse> list(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return PageResponse.of(transferService.list(CurrentCustomer.id(jwt), PageRequest.of(page, size)),
                TransferResponse::from);
    }
}
