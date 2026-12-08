package com.bank.customer.customer;

import com.bank.common.security.CurrentCustomer;
import com.bank.customer.customer.dto.CustomerResponse;
import com.bank.customer.customer.dto.RegisterCustomerRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/customers")
public class CustomerController {

    private final CustomerService customerService;

    public CustomerController(CustomerService customerService) {
        this.customerService = customerService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @SecurityRequirements
    @Operation(summary = "Register a new customer")
    public CustomerResponse register(@Valid @RequestBody RegisterCustomerRequest request) {
        return CustomerResponse.from(customerService.register(request));
    }

    @GetMapping("/me")
    @Operation(summary = "The authenticated customer")
    public CustomerResponse me(@AuthenticationPrincipal Jwt jwt) {
        return CustomerResponse.from(customerService.get(CurrentCustomer.id(jwt)));
    }
}
