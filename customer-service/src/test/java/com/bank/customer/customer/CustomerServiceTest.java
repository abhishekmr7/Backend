package com.bank.customer.customer;

import com.bank.common.error.ApiException;
import com.bank.common.error.ErrorCode;
import com.bank.customer.customer.dto.RegisterCustomerRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomerServiceTest {

    @Mock
    CustomerRepository repository;

    PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    CustomerService service;

    @BeforeEach
    void setUp() {
        service = new CustomerService(repository, encoder);
    }

    @Test
    void registerHashesPasswordWithBcryptAndNormalizesEmail() {
        when(repository.existsByEmail("ada@example.com")).thenReturn(false);
        when(repository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        service.register(new RegisterCustomerRequest("  Ada@Example.com ", "secret-password", " Ada "));

        ArgumentCaptor<Customer> saved = ArgumentCaptor.forClass(Customer.class);
        verify(repository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("ada@example.com");
        assertThat(saved.getValue().getFullName()).isEqualTo("Ada");
        assertThat(saved.getValue().getPasswordHash()).startsWith("$2").isNotEqualTo("secret-password");
        assertThat(encoder.matches("secret-password", saved.getValue().getPasswordHash())).isTrue();
    }

    @Test
    void registerRejectsDuplicateEmailWithConflict() {
        when(repository.existsByEmail("ada@example.com")).thenReturn(true);

        assertThatThrownBy(() -> service.register(new RegisterCustomerRequest("ada@example.com", "secret-password", "Ada")))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode())
                .isEqualTo(ErrorCode.CONFLICT);
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void authenticateRejectsWrongPassword() {
        Customer customer = new Customer("ada@example.com", encoder.encode("right-password"), "Ada");
        when(repository.findByEmail("ada@example.com")).thenReturn(Optional.of(customer));

        assertThatThrownBy(() -> service.authenticate("ada@example.com", "wrong-password"))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode())
                .isEqualTo(ErrorCode.UNAUTHORIZED);
    }

    @Test
    void authenticateRejectsUnknownEmailWithSameError() {
        when(repository.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.authenticate("nobody@example.com", "whatever"))
                .isInstanceOf(ApiException.class)
                .hasMessage("Invalid email or password");
    }

    @Test
    void authenticateAcceptsCorrectPassword() {
        Customer customer = new Customer("ada@example.com", encoder.encode("right-password"), "Ada");
        when(repository.findByEmail("ada@example.com")).thenReturn(Optional.of(customer));

        assertThat(service.authenticate("ADA@example.com", "right-password")).isSameAs(customer);
    }
}
