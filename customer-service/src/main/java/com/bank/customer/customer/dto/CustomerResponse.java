package com.bank.customer.customer.dto;

import com.bank.customer.customer.Customer;

import java.time.Instant;
import java.util.UUID;

public record CustomerResponse(UUID id, String email, String fullName, Instant createdAt) {

    public static CustomerResponse from(Customer customer) {
        return new CustomerResponse(customer.getId(), customer.getEmail(), customer.getFullName(), customer.getCreatedAt());
    }
}
