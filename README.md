# Banking Backend

Three independently deployable Spring Boot 3 / Java 21 microservices wired together with Docker Compose, PostgreSQL 16, Flyway, and HS256 JWT authentication.

## Architecture

```
                         +--------------------+
                         |  customer-service  |  :8081
                         |  (customers_db)    |
                         +---------+----------+
                                   | issues HS256 JWT
                                   v
  Client ---> JWT ---> +-----------+----------+
                       |                      |
                       v                      v
            +----------+---------+   +--------+-----------+
            |  account-service   |<--+  payment-service   |
            |  :8082             |   |  :8083             |
            |  (account_db)      |   |  (payment_db)      |
            +--------------------+   +--------------------+
                   HTTP /internal/** (X-Service-Token)
```

- **customer-service** (`:8081`): Registers customers, hashes passwords with BCrypt, and issues HS256 JWTs.
- **account-service** (`:8082`): Owns accounts, minor-unit balances (`BIGINT`), and the append-only `ledger_entries` table.
- **payment-service** (`:8083`): Owns idempotent transfers and orchestrates debits/credits against `account-service` over HTTP.

Each service exposes Swagger UI at `/swagger-ui.html` and exports its OpenAPI specification in `<service>/openapi.yaml`.

## How to Run

1. Copy `.env.example` to `.env` and fill in your secrets:
   ```bash
   cp .env.example .env
   ```
2. Start all three PostgreSQL 16 instances and all three services:
   ```bash
   docker compose up --build
   ```

## How to Test

Run the full unit, integration, and end-to-end test suite from the repository root:

```bash
mvn verify
```

Integration tests use Testcontainers (`postgres:16-alpine`) when Docker is available and automatically fall back to embedded PostgreSQL 16 otherwise. Force a specific backend with `-Dtest.postgres=testcontainers` or `-Dtest.postgres=embedded`.

## End-to-End Curl Walkthrough

```bash
# 1. Register a customer
curl -s -X POST http://localhost:8081/api/customers \
  -H "Content-Type: application/json" \
  -d '{"email":"ada@example.com","password":"correct-horse-battery","fullName":"Ada Lovelace"}'

# 2. Log in and capture the JWT
TOKEN=$(curl -s -X POST http://localhost:8081/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"ada@example.com","password":"correct-horse-battery"}' | jq -r .accessToken)

# 3. Open two EUR accounts
ACC1=$(curl -s -X POST http://localhost:8082/api/accounts \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"currency":"EUR"}' | jq -r .id)

ACC2=$(curl -s -X POST http://localhost:8082/api/accounts \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"currency":"EUR"}' | jq -r .id)

# 4. Fund ACC1 via the internal credit endpoint (100.00 EUR = 10000 cents)
curl -s -X POST http://localhost:8082/internal/accounts/$ACC1/credit \
  -H "X-Service-Token: $SERVICE_TOKEN" -H "Content-Type: application/json" \
  -d '{"amount":10000,"currency":"EUR","reference":"initial-deposit"}'

# 5. Transfer 35.00 EUR from ACC1 to ACC2
curl -s -X POST http://localhost:8083/api/transfers \
  -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: transfer-001" \
  -H "Content-Type: application/json" \
  -d "{\"fromAccountId\":\"$ACC1\",\"toAccountId\":\"$ACC2\",\"amount\":3500,\"currency\":\"EUR\"}"

# 6. Check balances and ledger
curl -s http://localhost:8082/api/accounts/$ACC1 -H "Authorization: Bearer $TOKEN"
curl -s http://localhost:8082/api/accounts/$ACC2 -H "Authorization: Bearer $TOKEN"
curl -s http://localhost:8082/api/accounts/$ACC1/ledger -H "Authorization: Bearer $TOKEN"
```
