# Architecture & Design Decisions

## 1. Maven Multi-Module Layout
The repository uses a single Maven multi-module build (`com.bank:banking-parent`) with six modules:

- `common` — shared error model (`ErrorResponse`, `ErrorCode`, `ApiException`, `GlobalExceptionHandler`), `JwtSupport` (HS256), `JsonSecurityErrorHandler`, `CurrentCustomer`, and `PageResponse`. Library only, no Spring Boot main class.
- `test-support` — shared `TestPostgres` bootstrap and `TestTokens` helper for integration tests.
- `customer-service` (port `8081`) — customer registration, BCrypt password hashing, login, and HS256 JWT issuance.
- `account-service` (port `8082`) — accounts, minor-unit balances, append-only ledger, and `/internal/**` debit/credit endpoints.
- `payment-service` (port `8083`) — idempotent transfers orchestrated over HTTP (`RestClient`) against `account-service`.
- `e2e-tests` — boots all three Spring Boot services on random ports against separate PostgreSQL databases and runs the end-to-end flow.

Each service builds an executable fat JAR (`exec` classifier) while keeping the plain JAR as the main artifact so `e2e-tests` can depend on all three services cleanly.

## 2. Why Three Services
- **Clear ownership**: `customer-service` owns identity, `account-service` owns balances and the ledger, and `payment-service` owns transfer orchestration and idempotency state.
- **No shared database**: each service has its own PostgreSQL 16 database and Flyway migration history. Services communicate strictly over HTTP.
- **Independent deployment & scaling**: each service has its own Spring Boot application, health probes (`/actuator/health`), OpenAPI spec, and Docker image target.

## 3. Idempotency Design
`POST /api/transfers` requires an `Idempotency-Key` header:
1. `TransferService` computes a deterministic SHA-256 `request_hash` over `fromAccountId|toAccountId|amount|currency`.
2. `transfers.idempotency_key` has a database `UNIQUE` constraint.
3. Reusing the same key with the same `request_hash` returns the original `Transfer` without calling `account-service` again.
4. Reusing the same key with a different `request_hash` is intended to fail with `409 DUPLICATE_REQUEST`.

## 4. Compensation Design
`payment-service` does not hold a database transaction open across HTTP calls:
1. Persist the transfer with status `PENDING`.
2. Call `POST /internal/accounts/{fromAccountId}/debit` on `account-service`. If this fails, mark the transfer `FAILED` and propagate the error.
3. Call `POST /internal/accounts/{toAccountId}/credit` on `account-service`. If this fails, `payment-service` is expected to issue a compensating credit on `fromAccountId` and mark the transfer `FAILED` so no transfer remains stuck in `PENDING`.
4. On success, mark the transfer `COMPLETED`.

## 5. Production Changes
In a production deployment:
- **Secrets management**: replace `.env` variables (`JWT_SECRET`, `SERVICE_TOKEN`, DB passwords) with a secrets manager (e.g., Vault, AWS Secrets Manager, or GCP Secret Manager) and rotate keys regularly.
- **Asynchronous saga / outbox**: replace synchronous in-request compensation with a transactional outbox + durable message broker (Kafka/RabbitMQ) and retry/DLQ handling so process crashes mid-transfer cannot strand money.
- **Managed auth**: replace self-signed HS256 symmetric JWTs with an OIDC/OAuth2 provider issuing asymmetric RS256/ES256 tokens verified via JWKS, and use mTLS or workload identity instead of a static `X-Service-Token`.

## 6. Unspecified Choices Made
- **Test PostgreSQL**: `TestPostgres` uses Testcontainers (`postgres:16-alpine`) when Docker is available and automatically falls back to Zonky `embedded-postgres` (PostgreSQL 16) when Docker is unavailable. Force either mode with `-Dtest.postgres=testcontainers|embedded`.
- **Internal lookup endpoint**: added `GET /internal/accounts/{id}` (protected by `X-Service-Token`) so `payment-service` can verify source account ownership and currency compatibility before debiting.
- **Transfer ownership**: `transfers` stores `customer_id` (verified against `fromAccountId` at creation) so `GET /api/transfers` and `GET /api/transfers/{id}` can enforce ownership locally.
- **Append-only ledger enforcement**: `LedgerEntry` is marked `@Immutable` in Hibernate and protected by a PostgreSQL `BEFORE UPDATE OR DELETE` trigger (`trg_ledger_entries_append_only`).
- **OpenAPI export**: `OpenApiExportIT` in each service verifies `/swagger-ui.html` and exports `/v3/api-docs.yaml` to `target/openapi.yaml` (copied to `<service>/openapi.yaml`).
