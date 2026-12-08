# Seeded Bugs (Benchmark Answer Key)

This repository contains 8 intentional bugs for benchmarking AI bug-fixing agents.
Each bug has a corresponding `@Disabled("BUG-00X: see BUGS.md")` test that verifies the correct behaviour.

| ID | Service | File & Method | Symptom | Correct Behaviour |
|---|---|---|---|---|
| BUG-001 | `account-service` | `AccountService.debit` | Debit below zero throws DB constraint violation (`500`) | `422 INSUFFICIENT_FUNDS`, balance unchanged |
| BUG-002 | `payment-service` | `TransferService.create` | Credit failure after debit leaves transfer `PENDING` with no reversal | Reverse the debit and mark transfer `FAILED` |
| BUG-003 | `payment-service` | `TransferService.create` | Reusing `Idempotency-Key` with different body returns `200` | `409 DUPLICATE_REQUEST` |
| BUG-004 | `payment-service` | `TransferService.create` | Negative `amount` is accepted (`amount == 0` check) | `400 VALIDATION_FAILED` |
| BUG-005 | `payment-service` | `TransferService.create` | Transfer where `fromAccountId == toAccountId` is accepted | `400 VALIDATION_FAILED` |
| BUG-006 | `account-service` | `AccountService.getAccount` | `GET /api/accounts/{id}` returns any customer's account | `404 NOT_FOUND` if caller does not own it |
| BUG-007 | `account-service` | `AccountService.debit` | Concurrent debits perform lost updates (no lock / no `@Version`) | Total debits never exceed funded amount |
| BUG-008 | `account-service` | `AccountService.close` | `DELETE /api/accounts/{id}` deletes non-zero balance accounts | `409 CONFLICT`, account kept |

## Reproductions

### BUG-001 (`account-service`)
- **Location**: `account-service/src/main/java/com/bank/account/account/AccountService.java` (`debit`)
- **Test**: `AccountApiIT#debitAboveBalanceReturns422InsufficientFundsAndKeepsBalance`
- **Curl**:
  ```bash
  curl -i -X POST http://localhost:8082/internal/accounts/$ACCOUNT_ID/debit \
    -H "X-Service-Token: $SERVICE_TOKEN" \
    -H "Content-Type: application/json" \
    -d '{"amount":999999,"currency":"EUR","reference":"overdraw"}'
  ```

### BUG-002 (`payment-service`)
- **Location**: `payment-service/src/main/java/com/bank/payment/transfer/TransferService.java` (`create`)
- **Tests**:
  - `TransferServiceTest#createReversesDebitAndMarksFailedWhenCreditFails`
  - `PaymentApiIT#creditFailureReversesDebitAndEndsAsFailed`

### BUG-003 (`payment-service`)
- **Location**: `payment-service/src/main/java/com/bank/payment/transfer/TransferService.java` (`create`)
- **Tests**:
  - `TransferServiceTest#createIdempotencyWithDifferentBodyThrowsDuplicateRequest`
  - `PaymentApiIT#idempotencySameKeyDifferentBodyReturns409DuplicateRequest`
- **Curl**:
  ```bash
  curl -i -X POST http://localhost:8083/api/transfers \
    -H "Authorization: Bearer $TOKEN" \
    -H "Idempotency-Key: same-key" \
    -H "Content-Type: application/json" \
    -d '{"fromAccountId":"'$ACC1'","toAccountId":"'$ACC2'","amount":100,"currency":"EUR"}'

  curl -i -X POST http://localhost:8083/api/transfers \
    -H "Authorization: Bearer $TOKEN" \
    -H "Idempotency-Key: same-key" \
    -H "Content-Type: application/json" \
    -d '{"fromAccountId":"'$ACC1'","toAccountId":"'$ACC2'","amount":200,"currency":"EUR"}'
  ```

### BUG-004 (`payment-service`)
- **Location**: `payment-service/src/main/java/com/bank/payment/transfer/TransferService.java` (`create`)
- **Test**: `TransferServiceTest#createRejectsNegativeAmount`
- **Curl**:
  ```bash
  curl -i -X POST http://localhost:8083/api/transfers \
    -H "Authorization: Bearer $TOKEN" \
    -H "Idempotency-Key: neg-1" \
    -H "Content-Type: application/json" \
    -d '{"fromAccountId":"'$ACC1'","toAccountId":"'$ACC2'","amount":-100,"currency":"EUR"}'
  ```

### BUG-005 (`payment-service`)
- **Location**: `payment-service/src/main/java/com/bank/payment/transfer/TransferService.java` (`create`)
- **Test**: `TransferServiceTest#createRejectsSameAccountTransfer`
- **Curl**:
  ```bash
  curl -i -X POST http://localhost:8083/api/transfers \
    -H "Authorization: Bearer $TOKEN" \
    -H "Idempotency-Key: self-1" \
    -H "Content-Type: application/json" \
    -d '{"fromAccountId":"'$ACC1'","toAccountId":"'$ACC1'","amount":100,"currency":"EUR"}'
  ```

### BUG-006 (`account-service`)
- **Location**: `account-service/src/main/java/com/bank/account/account/AccountService.java` (`getAccount`)
- **Test**: `AccountApiIT#customerACannotReadCustomerBsAccount`
- **Curl**:
  ```bash
  curl -i http://localhost:8082/api/accounts/$CUSTOMER_B_ACCOUNT_ID \
    -H "Authorization: Bearer $CUSTOMER_A_TOKEN"
  ```

### BUG-007 (`account-service`)
- **Location**: `account-service/src/main/java/com/bank/account/account/AccountService.java` (`debit`) and `AccountRepository#updateBalance`
- **Test**: `ConcurrentDebitIT#concurrentDebitsNeverExceedTheFundedAmount`

### BUG-008 (`account-service`)
- **Location**: `account-service/src/main/java/com/bank/account/account/AccountService.java` (`close`)
- **Test**: `AccountApiIT#closeAccountWithNonZeroBalanceReturns409AndKeepsAccount`
- **Curl**:
  ```bash
  curl -i -X DELETE http://localhost:8082/api/accounts/$FUNDED_ACCOUNT_ID \
    -H "Authorization: Bearer $TOKEN"
  ```
