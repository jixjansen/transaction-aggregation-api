# Transaction Aggregation API

A production-grade Spring Boot REST API that aggregates customer financial data (accounts + transactions) from PostgreSQL into a unified response. Built as a Capitec Bank SE1→SE2 promotion submission.

**Tech:** Java 25 · Spring Boot 3.5 · PostgreSQL 16 · Flyway · Docker · Fly.io · Sentry · Grafana Cloud

**Live:** https://transaction-aggregation-api.fly.dev

---

## Quick Start (Docker Compose)

Requires: Docker + Docker Compose

```bash
JWT_SECRET=your-secret-at-least-32-chars docker compose up --build
```

The app starts on http://localhost:8080.
Swagger UI: http://localhost:8080/swagger-ui.html

---

## Get a Token

```bash
curl -s -X POST http://localhost:8080/api/v1/auth/token \
  -H "Content-Type: application/json" \
  -d '{"username":"client","password":"password123"}' | jq .
```

Response:
```json
{
  "token": "eyJ...",
  "expiresIn": 3600
}
```

---

## Call the API

```bash
# Get a customer ID from the seed data
TOKEN=$(curl -s -X POST http://localhost:8080/api/v1/auth/token \
  -H "Content-Type: application/json" \
  -d '{"username":"client","password":"password123"}' | jq -r .token)

# List all customers (pick a customerId from the response)
curl -s http://localhost:8080/api/v1/customers/{CUSTOMER_ID}/summary \
  -H "Authorization: Bearer $TOKEN" | jq .
```

### Available Endpoints

| Method | Path | Description |
|---|---|---|
| `POST` | `/api/v1/auth/token` | Get JWT token |
| `GET` | `/api/v1/customers/{customerId}/summary` | Aggregated summary |
| `GET` | `/api/v1/customers/{customerId}/accounts` | Customer accounts |
| `GET` | `/api/v1/accounts/{accountId}/transactions` | Account transactions |
| `GET` | `/actuator/health` | Health check |
| `GET` | `/swagger-ui.html` | API docs |

---

## Build + Run Locally (Maven)

Requires: Java 25 + Maven + PostgreSQL on localhost:5432

```bash
createdb transaction_aggregation
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

---

## Run Tests

Requires: PostgreSQL on localhost:5432

```bash
createdb transaction_aggregation_test
mvn test -Dspring.profiles.active=test
```

---

## Seed Data

Flyway applies migrations automatically on startup:
- `V1__schema.sql` — creates `accounts`, `transactions`, `users` tables + indexes
- `V2__seed.sql` — seeds 100 customers, 300 accounts, 15 000 transactions, 2 users

**Default credentials:** `client` / `password123` or `admin` / `password123`

---

## GitHub Actions Secrets Required

| Secret | Description |
|---|---|
| `JWT_SECRET` | HS256 signing key (min 32 chars) |
| `FLY_DATABASE_URL` | Fly Postgres JDBC URL |
| `DB_USERNAME` | Database username |
| `DB_PASSWORD` | Database password |
| `FLY_API_TOKEN` | Fly.io API token (`fly auth token`) |
| `GHCR_TOKEN` | GitHub PAT with `write:packages` scope |
| `SENTRY_DSN` | Sentry project DSN (free at sentry.io) |
| `GRAFANA_CLOUD_PROMETHEUS_URL` | Grafana Cloud remote write URL |
| `GRAFANA_CLOUD_API_KEY` | Grafana Cloud API key |

---

## CI/CD Pipeline

- **CI** (`ci.yml`) — triggers on every push: build JAR → run tests against real Postgres
- **Deploy** (`deploy.yml`) — triggers on `main` after CI passes: build + push Docker image to ghcr.io → deploy to Fly.io

Re-running a failed deploy from the GitHub Actions UI is sufficient — no local `flyctl` needed.
