package com.bank.customer.customer;

import com.bank.common.error.ApiException;
import com.bank.common.error.ErrorCode;
import com.bank.customer.customer.dto.RegisterCustomerRequest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.UUID;

@Service
public class CustomerService {

    private final CustomerRepository customers;
    private final PasswordEncoder passwordEncoder;

    public CustomerService(CustomerRepository customers, PasswordEncoder passwordEncoder) {
        this.customers = customers;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public Customer register(RegisterCustomerRequest request) {
        String email = normalizeEmail(request.email());
        if (customers.existsByEmail(email)) {
            throw new ApiException(ErrorCode.CONFLICT, "Email is already registered");
        }
        Customer customer = new Customer(email, passwordEncoder.encode(request.password()), request.fullName().trim());
        try {
            return customers.saveAndFlush(customer);
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(ErrorCode.CONFLICT, "Email is already registered");
        }
    }

    @Transactional(readOnly = true)
    public Customer get(UUID id) {
        return customers.findById(id)
                .orElseThrow(() -> ApiException.notFound("Customer not found"));
    }

    @Transactional(readOnly = true)
    public Customer authenticate(String email, String rawPassword) {
        return customers.findByEmail(normalizeEmail(email))
                .filter(c -> passwordEncoder.matches(rawPassword, c.getPasswordHash()))
                .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHORIZED, "Invalid email or password"));
    }

    static String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}
