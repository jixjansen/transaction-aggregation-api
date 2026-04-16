# Transaction Aggregation API — Design Spec
**Date:** 2026-04-16
**Author:** Marinus Jansen van Vuuren
**Purpose:** SE1 → SE2 promotion submission — Capitec Bank engineering promotion programme

---

## 1. Overview

A production-grade Spring Boot REST API that aggregates customer financial data (accounts + transactions) from a PostgreSQL database into a single unified response. Demonstrates multi-source aggregation, JWT security, layered architecture, CI/CD via GitHub Actions, and deployment to Fly.io.

**Promotion route:** Backend — Transaction Aggregation API

---

## 2. Architecture

### Layers
```
Controller → Service → Repository → PostgreSQL
```

Standard 3-layer architecture appropriate for SE2. Clean separation of concerns — controller handles HTTP concerns only, service owns business logic and aggregation, repository owns data access.

### Package Structure
```
za.co.capitecbank.transactionaggregation
├── controller
│   ├── AuthController.java
│   ├── TransactionAggregationController.java
│   └── model/                        # Request/response DTOs
├── service
│   ├── AuthService.java
│   └── AggregationService.java
├── repository
│   ├── AccountRepository.java
│   ├── TransactionRepository.java
│   └── UserRepository.java
├── domain
│   ├── Account.java
│   ├── Transaction.java
│   └── User.java
├── config
│   ├── SecurityConfig.java
│   ├── JwtConfig.java
│   └── properties/
├── exception
│   ├── GlobalExceptionHandler.java
│   └── CustomerNotFoundException.java
└── Application.java
```

---

## 3. Domain Model

### Tables

**`accounts`**
| Column | Type | Notes |
|---|---|---|
| `id` | UUID | PK |
| `customer_id` | UUID | FK, indexed |
| `account_number` | VARCHAR | Unique |
| `account_type` | ENUM | CHEQUE / SAVINGS / CREDIT |
| `balance` | DECIMAL(19,4) | |
| `currency` | VARCHAR(3) | Default ZAR |
| `status` | ENUM | ACTIVE / INACTIVE / SUSPENDED |
| `created_at` | TIMESTAMP | |

**`transactions`**
| Column | Type | Notes |
|---|---|---|
| `id` | UUID | PK |
| `account_id` | UUID | FK → accounts.id, indexed |
| `reference` | VARCHAR | Unique |
| `amount` | DECIMAL(19,4) | |
| `type` | ENUM | DEBIT / CREDIT |
| `description` | VARCHAR | |
| `transaction_date` | TIMESTAMP | Indexed |
| `status` | ENUM | PENDING / COMPLETED / FAILED / REVERSED |

**`users`**
| Column | Type | Notes |
|---|---|---|
| `id` | UUID | PK |
| `username` | VARCHAR | Unique |
| `password_hash` | VARCHAR | BCrypt |
| `role` | VARCHAR | ROLE_CLIENT / ROLE_ADMIN |
| `enabled` | BOOLEAN | |

### Seed Data (Flyway V2__seed.sql)
| Entity | Count | Method |
|---|---|---|
| Customers | 100 | `generate_series` |
| Accounts | 300 | ~3 per customer, mixed types |
| Transactions | 15 000 | ~50 per account, spread across 12 months |
| Users | 2 | `admin` (ROLE_ADMIN), `client` (ROLE_CLIENT) |

---

## 4. API Endpoints

### Public
| Method | Path | Description |
|---|---|---|
| `POST` | `/api/v1/auth/token` | Issue HS256 JWT for valid credentials |
| `GET` | `/actuator/health` | Liveness/readiness — used by Docker + Fly health checks |
| `GET` | `/swagger-ui/index.html` | OpenAPI documentation |

### Protected (requires `Authorization: Bearer <token>`)
| Method | Path | Description |
|---|---|---|
| `GET` | `/api/v1/customers/{customerId}/summary` | Aggregate accounts + transactions for customer |
| `GET` | `/api/v1/customers/{customerId}/accounts` | List accounts for customer |
| `GET` | `/api/v1/accounts/{accountId}/transactions` | List transactions for account |

### Summary Response Shape
```json
{
  "customerId": "uuid",
  "totalAccounts": 3,
  "totalBalance": 52340.00,
  "currency": "ZAR",
  "accounts": [
    {
      "accountNumber": "...",
      "accountType": "CHEQUE",
      "balance": 12000.00,
      "status": "ACTIVE",
      "transactionCount": 50,
      "totalDebits": 8500.00,
      "totalCredits": 20500.00,
      "recentTransactions": [ ... ]
    }
  ]
}
```

---

## 5. Security

### Auth Flow
1. `POST /api/v1/auth/token` — credentials validated against `users` table (BCrypt)
2. App returns signed HS256 JWT with `role` claim and 1-hour expiry
3. All `/api/v1/**` endpoints require `Authorization: Bearer <token>`
4. `SecurityConfig` validates JWT using `JWT_SECRET` env var — stateless, no session

### Spring Security Configuration
- Inbound: `oauth2ResourceServer` with custom HS256 decoder (not the standard JWK-based decoder — self-contained)
- JWT `role` claim mapped to Spring `GrantedAuthority`
- CSRF disabled (stateless API)
- Session: `STATELESS`

### Secrets — environment variables only, never in code
| Secret | Where set |
|---|---|
| `JWT_SECRET` | GitHub Actions secret → Fly secret |
| `DATABASE_URL` | GitHub Actions secret → Fly secret |
| `DB_USERNAME` | GitHub Actions secret → Fly secret |
| `DB_PASSWORD` | GitHub Actions secret → Fly secret |
| `FLY_API_TOKEN` | GitHub Actions secret only |
| `GHCR_TOKEN` | GitHub Actions secret only |
| `SENTRY_DSN` | GitHub Actions secret → Fly secret |
| `GRAFANA_CLOUD_PROMETHEUS_URL` | GitHub Actions secret → Fly secret |
| `GRAFANA_CLOUD_API_KEY` | GitHub Actions secret → Fly secret |

---

## 6. Spring Profiles

| Profile | When | DB | Security |
|---|---|---|---|
| `local` | Docker Compose locally | `localhost:5432` | JWT enabled |
| `test` | GitHub Actions CI | `localhost:5432` (GH service container) | JWT bypassed via `@TestConfiguration` |
| `prod` | Fly.io | `DATABASE_URL` env var | JWT enabled |

---

## 7. Testing Strategy

| Test Class | Type | Coverage |
|---|---|---|
| `AggregationServiceTest` | Unit (Mockito) | Fan-out logic, merge, no-accounts edge case, no-transactions edge case |
| `TransactionAggregationControllerTest` | Unit (MockMvc) | HTTP status codes, request validation, 401/403 responses |
| `AggregationIntegrationTest` | Integration (`@SpringBootTest`) | Full stack against real Postgres — seed → call → assert response + asserts response time < 500ms with 15k transactions loaded |
| `AuthIntegrationTest` | Integration | Token issuance, invalid credentials → 401, expired token → 401 |

Integration tests use `spring.profiles.active=test` — JWT bypassed, real Postgres service container.

---

## 8. Dockerfile (Multi-stage)

```
Stage 1: builder  (eclipse-temurin:25-jdk-alpine)
  - mvn clean package -DskipTests
  - Output: target/transaction-aggregation-api.jar

Stage 2: runtime  (eclipse-temurin:25-jre-alpine)
  - Copy JAR from builder
  - Non-root user (uid 1000)
  - EXPOSE 8080
  - ENV TZ="Africa/Johannesburg"
  - HEALTHCHECK → /actuator/health
  - ENTRYPOINT exec java $JAVA_OPTS -jar app.jar
```

### docker-compose.yml (local spin-up from scratch)
```yaml
services:
  postgres:
    image: postgres:16
    environment: POSTGRES_DB, POSTGRES_USER, POSTGRES_PASSWORD
    volumes: ./init.sql (Flyway migrations applied by app on startup)
  app:
    build: .
    depends_on: postgres
    environment: JWT_SECRET, DATABASE_URL, DB_USERNAME, DB_PASSWORD
    ports: "8080:8080"
```

**Reviewer command:** `JWT_SECRET=somesecret docker compose up --build`

---

## 9. GitHub Actions Workflows

### `ci.yml` — triggers on push to any branch

```
Job 1: build
  - checkout
  - setup-java 25 (temurin)
  - mvn clean package -DskipTests
  - upload JAR artifact
  - timeout-minutes: 10

Job 2: test  (needs: build)
  - postgres:16 service container (localhost:5432)
  - download JAR artifact
  - mvn test -Dspring.profiles.active=test
  - upload test results
  - timeout-minutes: 15
```

### `deploy.yml` — triggers on push to `main`, after `ci.yml` completes successfully

```
Job 1: push-image  (needs: ci workflow_run success)
  - checkout
  - setup-java 25 (temurin)
  - mvn clean package -DskipTests
  - docker login ghcr.io (GHCR_TOKEN)
  - docker build + push → ghcr.io/<owner>/transaction-aggregation-api:latest
  - timeout-minutes: 15

Job 2: deploy  (needs: push-image, if: success())
  - install flyctl
  - fly secrets set JWT_SECRET DATABASE_URL DB_USERNAME DB_PASSWORD
  - fly deploy --image ghcr.io/...:latest --wait-timeout 120
  - fly status
  - timeout-minutes: 10
```

**Resilience rules:**
- Every job has `timeout-minutes` — no hung pipelines
- `deploy` guarded by `if: success()` — never deploys broken image
- `fly secrets set` runs every deploy — secrets always fresh on re-run
- Re-running failed `deploy` job from GitHub Actions UI is sufficient — no local `flyctl` needed

---

## 10. Technology Stack

| Concern | Choice |
|---|---|
| Language | Java 25 |
| Framework | Spring Boot 3.5 |
| Security | Spring Security + custom HS256 JWT |
| Database | PostgreSQL 16 |
| ORM | Spring Data JPA (Hibernate) |
| Migrations | Flyway |
| Build | Maven |
| API Docs | springdoc-openapi (Swagger UI) |
| Observability | Spring Actuator + Micrometer + Grafana Cloud (Prometheus remote write) |
| Error tracking | Sentry (sentry-spring-boot-starter) |
| Containerisation | Docker (multi-stage) |
| Local orchestration | Docker Compose |
| CI | GitHub Actions (`ci.yml`) |
| CD | GitHub Actions (`deploy.yml`) + Fly.io |
| Container Registry | GitHub Container Registry (ghcr.io) |
| Hosting | Fly.io (Johannesburg region — `jnb`) |
| Code style | Lombok, Palantir Java Format |

---

## 11. Observability & Error Monitoring

### Error Tracking — Sentry
- `sentry-spring-boot-starter` dependency added to `pom.xml`
- Automatically captures all unhandled exceptions with full stack trace, request context, and user info
- No code changes needed — Sentry integrates via Spring Boot auto-configuration
- `SENTRY_DSN` injected as environment variable (GitHub Actions secret → Fly secret)
- Free tier: unlimited errors, 5k transactions/month — sufficient for a demo/submission

### Metrics — Grafana Cloud (Prometheus remote write)
- `micrometer-registry-prometheus` already in the stack (carried over from existing Capitec service patterns)
- Spring Actuator exposes `/actuator/prometheus` out of the box
- Grafana Cloud free tier accepts Prometheus remote write — no sidecar or agent needed
- Config in `application.yml`:
  ```yaml
  management:
    prometheus:
      metrics:
        export:
          pushgateway:
            enabled: false
      rsocket:
        enabled: false
  ```
  Remote write URL + API key injected via `GRAFANA_CLOUD_PROMETHEUS_URL` and `GRAFANA_CLOUD_API_KEY` env vars
- Dashboards: JVM heap, request rate, response time percentiles, DB connection pool, active transactions

### Additional Secrets
| Secret | Where set |
|---|---|
| `SENTRY_DSN` | GitHub Actions secret → Fly secret |
| `GRAFANA_CLOUD_PROMETHEUS_URL` | GitHub Actions secret → Fly secret |
| `GRAFANA_CLOUD_API_KEY` | GitHub Actions secret → Fly secret |

---

## 12. Out of Scope

- Frontend UI
- External IdP (Keycloak/OAuth2 client credentials) — HS256 self-contained auth is sufficient for SE2
- Caching layer
- Message queues
- Multi-region deployment
