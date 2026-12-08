package com.bank.customer.auth;

import com.bank.customer.customer.Customer;
import com.bank.customer.customer.CustomerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final CustomerService customerService;
    private final TokenService tokenService;

    public AuthController(CustomerService customerService, TokenService tokenService) {
        this.customerService = customerService;
        this.tokenService = tokenService;
    }

    @PostMapping("/login")
    @SecurityRequirements
    @Operation(summary = "Exchange email and password for an access token")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        Customer customer = customerService.authenticate(request.email(), request.password());
        TokenService.IssuedToken token = tokenService.issue(customer);
        return new LoginResponse(token.accessToken(), token.expiresIn());
    }

    public record LoginRequest(@NotBlank String email, @NotBlank String password) {
    }

    public record LoginResponse(String accessToken, long expiresIn) {
    }
}
