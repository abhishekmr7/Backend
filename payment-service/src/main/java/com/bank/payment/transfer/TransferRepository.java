package com.bank.payment.transfer;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface TransferRepository extends JpaRepository<Transfer, UUID> {

    Optional<Transfer> findByIdempotencyKey(String idempotencyKey);

    Optional<Transfer> findByIdAndCustomerId(UUID id, UUID customerId);

    Page<Transfer> findByCustomerIdOrderByCreatedAtDescIdDesc(UUID customerId, Pageable pageable);
}
