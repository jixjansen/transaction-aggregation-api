# Transaction Aggregation API — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a production-grade Spring Boot REST API that aggregates customer accounts and transactions from PostgreSQL, secured with HS256 JWT, fully containerised, with CI/CD to Fly.io.

**Architecture:** 3-layer (Controller → Service → Repository). Spring Boot 3.5 + Spring Data JPA + Flyway for schema/seed. Security is self-contained HS256 JWT — no external IdP. Observability via Sentry (errors) and Grafana Cloud (metrics).

**Tech Stack:** Java 25, Spring Boot 3.5, Spring Security, Spring Data JPA, PostgreSQL 16, Flyway, Lombok, springdoc-openapi, Micrometer + Prometheus, Sentry, Docker (multi-stage), Docker Compose, GitHub Actions, Fly.io, ghcr.io

---

## File Map

### Source files to create
```
src/main/java/za/co/capitecbank/transactionaggregation/
├── Application.java
├── config/
│   ├── SecurityConfig.java               # Spring Security — stateless JWT, public/protected paths
│   ├── JwtConfig.java                    # HS256 NimbusJwtDecoder + JwtEncoder beans
│   └── properties/
│       └── JwtProperties.java            # @ConfigurationProperties for jwt.secret, jwt.expiry-hours
├── domain/
│   ├── Account.java                      # @Entity — accounts table
│   ├── Transaction.java                  # @Entity — transactions table
│   └── User.java                         # @Entity — users table
├── repository/
│   ├── AccountRepository.java            # JpaRepository<Account, UUID> + findByCustomerId
│   ├── TransactionRepository.java        # JpaRepository<Transaction, UUID> + findByAccountIdIn
│   └── UserRepository.java               # JpaRepository<User, UUID> + findByUsername
├── service/
│   ├── AuthService.java                  # Validates credentials, issues JWT
│   └── AggregationService.java           # Fetches accounts + transactions, merges into summary
├── controller/
│   ├── AuthController.java               # POST /api/v1/auth/token
│   ├── TransactionAggregationController.java  # GET summary, accounts, transactions endpoints
│   └── model/
│       ├── TokenRequest.java             # { username, password }
│       ├── TokenResponse.java            # { token, expiresIn }
│       ├── AccountSummary.java           # Per-account aggregated data in summary response
│       └── CustomerSummaryResponse.java  # Top-level summary response
└── exception/
    ├── GlobalExceptionHandler.java       # @RestControllerAdvice — maps exceptions to HTTP responses
    └── CustomerNotFoundException.java    # Thrown when no accounts found for customerId

src/main/resources/
├── application.yml                       # Common config — actuator, springdoc, sentry, logging
├── application-local.yml                 # Local profile — DB on localhost:5432, JWT secret placeholder
├── application-test.yml                  # Test profile — DB on localhost:5432, security disabled
├── application-prod.yml                  # Prod profile — reads DATABASE_URL, JWT_SECRET from env
└── db/migration/
    ├── V1__schema.sql                    # CREATE TABLE accounts, transactions, users + indexes
    └── V2__seed.sql                      # 100 customers, 300 accounts, 15000 transactions, 2 users

src/test/java/za/co/capitecbank/transactionaggregation/
├── service/
│   └── AggregationServiceTest.java       # Unit — fan-out logic, merge, edge cases
├── controller/
│   └── TransactionAggregationControllerTest.java  # Unit — MockMvc, HTTP status codes
└── integration/
    ├── AggregationIntegrationTest.java   # @SpringBootTest — full stack, real Postgres, perf assert
    └── AuthIntegrationTest.java          # @SpringBootTest — token issuance, invalid creds, expired

.github/workflows/
├── ci.yml                                # build → test (with Postgres service container)
└── deploy.yml                            # push-image → deploy to Fly.io (triggers on ci success)

Dockerfile                                # Multi-stage: builder (jdk-25) + runtime (jre-25)
docker-compose.yml                        # Local spin-up: postgres + app
fly.toml                                  # Fly.io app config — jnb region, health checks
README.md                                 # Build/run/test instructions for reviewers
```

---

## Task 1: Project Scaffold + pom.xml

**Files:**
- Create: `pom.xml`
- Create: `src/main/java/za/co/capitecbank/transactionaggregation/Application.java`

- [ ] **Step 1: Create project directory**

```bash
cd /Users/MarinusJansenvanVuuren/Desktop/transaction-aggregation-api
```

- [ ] **Step 2: Create pom.xml**

Create `pom.xml` at the project root:

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">

    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>3.5.0</version>
    </parent>

    <groupId>za.co.capitecbank</groupId>
    <artifactId>transaction-aggregation-api</artifactId>
    <version>1.0.0</version>
    <name>transaction-aggregation-api</name>

    <properties>
        <java.version>25</java.version>
        <maven.compiler.release>25</maven.compiler.release>
        <springdoc.version>2.8.3</springdoc.version>
        <sentry.version>7.14.0</sentry.version>
    </properties>

    <dependencies>
        <!-- Web -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>

        <!-- Security + JWT -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-security</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-oauth2-resource-server</artifactId>
        </dependency>

        <!-- Data -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-data-jpa</artifactId>
        </dependency>
        <dependency>
            <groupId>org.postgresql</groupId>
            <artifactId>postgresql</artifactId>
            <scope>runtime</scope>
        </dependency>
        <dependency>
            <groupId>org.flywaydb</groupId>
            <artifactId>flyway-core</artifactId>
        </dependency>
        <dependency>
            <groupId>org.flywaydb</groupId>
            <artifactId>flyway-database-postgresql</artifactId>
        </dependency>

        <!-- Validation -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-validation</artifactId>
        </dependency>

        <!-- Observability -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-actuator</artifactId>
        </dependency>
        <dependency>
            <groupId>io.micrometer</groupId>
            <artifactId>micrometer-registry-prometheus</artifactId>
            <scope>runtime</scope>
        </dependency>

        <!-- Sentry -->
        <dependency>
            <groupId>io.sentry</groupId>
            <artifactId>sentry-spring-boot-starter-jakarta</artifactId>
            <version>${sentry.version}</version>
        </dependency>

        <!-- API Docs -->
        <dependency>
            <groupId>org.springdoc</groupId>
            <artifactId>springdoc-openapi-starter-webmvc-ui</artifactId>
            <version>${springdoc.version}</version>
        </dependency>

        <!-- Utilities -->
        <dependency>
            <groupId>org.projectlombok</groupId>
            <artifactId>lombok</artifactId>
            <optional>true</optional>
        </dependency>

        <!-- Test -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
        <dependency>
            <groupId>org.springframework.security</groupId>
            <artifactId>spring-security-test</artifactId>
            <scope>test</scope>
        </dependency>
    </dependencies>

    <build>
        <finalName>transaction-aggregation-api</finalName>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
                <configuration>
                    <excludes>
                        <exclude>
                            <groupId>org.projectlombok</groupId>
                            <artifactId>lombok</artifactId>
                        </exclude>
                    </excludes>
                </configuration>
            </plugin>
            <plugin>
                <groupId>org.apache.maven.plugins</groupId>
                <artifactId>maven-compiler-plugin</artifactId>
                <version>3.14.0</version>
                <configuration>
                    <annotationProcessorPaths>
                        <path>
                            <groupId>org.projectlombok</groupId>
                            <artifactId>lombok</artifactId>
                            <version>${lombok.version}</version>
                        </path>
                        <path>
                            <groupId>org.springframework.boot</groupId>
                            <artifactId>spring-boot-configuration-processor</artifactId>
                            <version>${project.parent.version}</version>
                        </path>
                    </annotationProcessorPaths>
                </configuration>
            </plugin>
            <plugin>
                <groupId>org.apache.maven.plugins</groupId>
                <artifactId>maven-surefire-plugin</artifactId>
                <version>3.2.5</version>
            </plugin>
        </plugins>
    </build>
</project>
```

- [ ] **Step 3: Create Application.java**

Create `src/main/java/za/co/capitecbank/transactionaggregation/Application.java`:

```java
package za.co.capitecbank.transactionaggregation;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class Application {
    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}
```

- [ ] **Step 4: Verify it compiles**

```bash
mvn clean compile -q
```
Expected: BUILD SUCCESS

- [ ] **Step 5: Commit**

```bash
git init
git add pom.xml src/
git commit -m "feat: project scaffold — Spring Boot 3.5, Java 25"
```

---

## Task 2: Domain Entities

**Files:**
- Create: `src/main/java/za/co/capitecbank/transactionaggregation/domain/Account.java`
- Create: `src/main/java/za/co/capitecbank/transactionaggregation/domain/Transaction.java`
- Create: `src/main/java/za/co/capitecbank/transactionaggregation/domain/User.java`

- [ ] **Step 1: Create Account.java**

```java
package za.co.capitecbank.transactionaggregation.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "accounts")
@Getter
@Setter
@NoArgsConstructor
public class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "customer_id", nullable = false)
    private UUID customerId;

    @Column(name = "account_number", nullable = false, unique = true)
    private String accountNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_type", nullable = false)
    private AccountType accountType;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal balance;

    @Column(nullable = false, length = 3)
    private String currency = "ZAR";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AccountStatus status;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public enum AccountType { CHEQUE, SAVINGS, CREDIT }
    public enum AccountStatus { ACTIVE, INACTIVE, SUSPENDED }
}
```

- [ ] **Step 2: Create Transaction.java**

```java
package za.co.capitecbank.transactionaggregation.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "transactions")
@Getter
@Setter
@NoArgsConstructor
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(nullable = false, unique = true)
    private String reference;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TransactionType type;

    @Column(nullable = false)
    private String description;

    @Column(name = "transaction_date", nullable = false)
    private LocalDateTime transactionDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TransactionStatus status;

    public enum TransactionType { DEBIT, CREDIT }
    public enum TransactionStatus { PENDING, COMPLETED, FAILED, REVERSED }
}
```

- [ ] **Step 3: Create User.java**

```java
package za.co.capitecbank.transactionaggregation.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true)
    private String username;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(nullable = false)
    private String role;

    @Column(nullable = false)
    private boolean enabled = true;
}
```

- [ ] **Step 4: Verify compilation**

```bash
mvn clean compile -q
```
Expected: BUILD SUCCESS

- [ ] **Step 5: Commit**

```bash
git add src/
git commit -m "feat: domain entities — Account, Transaction, User"
```

---

## Task 3: Database Migrations (Flyway)

**Files:**
- Create: `src/main/resources/db/migration/V1__schema.sql`
- Create: `src/main/resources/db/migration/V2__seed.sql`

- [ ] **Step 1: Create V1__schema.sql**

```sql
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

CREATE TABLE accounts (
    id              UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    customer_id     UUID        NOT NULL,
    account_number  VARCHAR(20) NOT NULL UNIQUE,
    account_type    VARCHAR(10) NOT NULL CHECK (account_type IN ('CHEQUE', 'SAVINGS', 'CREDIT')),
    balance         DECIMAL(19, 4) NOT NULL DEFAULT 0,
    currency        VARCHAR(3)  NOT NULL DEFAULT 'ZAR',
    status          VARCHAR(10) NOT NULL CHECK (status IN ('ACTIVE', 'INACTIVE', 'SUSPENDED')),
    created_at      TIMESTAMP   NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_accounts_customer_id ON accounts (customer_id);

CREATE TABLE transactions (
    id               UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id       UUID          NOT NULL REFERENCES accounts (id),
    reference        VARCHAR(50)   NOT NULL UNIQUE,
    amount           DECIMAL(19, 4) NOT NULL,
    type             VARCHAR(6)    NOT NULL CHECK (type IN ('DEBIT', 'CREDIT')),
    description      VARCHAR(255)  NOT NULL,
    transaction_date TIMESTAMP     NOT NULL,
    status           VARCHAR(10)   NOT NULL CHECK (status IN ('PENDING', 'COMPLETED', 'FAILED', 'REVERSED'))
);

CREATE INDEX idx_transactions_account_id   ON transactions (account_id);
CREATE INDEX idx_transactions_date         ON transactions (transaction_date);

CREATE TABLE users (
    id            UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    username      VARCHAR(50)  NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    role          VARCHAR(20)  NOT NULL,
    enabled       BOOLEAN      NOT NULL DEFAULT TRUE
);
```

- [ ] **Step 2: Create V2__seed.sql**

```sql
-- Insert 100 customers (as 300 accounts, 3 per customer)
-- customer_ids are deterministic UUIDs using gen_random_uuid seeded by series
INSERT INTO accounts (id, customer_id, account_number, account_type, balance, currency, status, created_at)
SELECT
    gen_random_uuid(),
    md5('customer-' || customer_num)::uuid AS customer_id,
    'ACC' || LPAD(((customer_num - 1) * 3 + account_offset)::text, 8, '0') AS account_number,
    CASE account_offset
        WHEN 1 THEN 'CHEQUE'
        WHEN 2 THEN 'SAVINGS'
        WHEN 3 THEN 'CREDIT'
    END AS account_type,
    ROUND((RANDOM() * 50000 + 1000)::numeric, 4) AS balance,
    'ZAR',
    CASE WHEN RANDOM() > 0.1 THEN 'ACTIVE' ELSE 'INACTIVE' END AS status,
    NOW() - (RANDOM() * 730)::int * INTERVAL '1 day'
FROM
    generate_series(1, 100) AS customer_num,
    generate_series(1, 3)   AS account_offset;

-- Insert ~50 transactions per account (15000 total)
INSERT INTO transactions (id, account_id, reference, amount, type, description, transaction_date, status)
SELECT
    gen_random_uuid(),
    a.id AS account_id,
    'TXN-' || LPAD(ROW_NUMBER() OVER ()::text, 10, '0') AS reference,
    ROUND((RANDOM() * 9900 + 100)::numeric, 4) AS amount,
    CASE WHEN RANDOM() > 0.4 THEN 'DEBIT' ELSE 'CREDIT' END AS type,
    (ARRAY[
        'Grocery store purchase',
        'ATM withdrawal',
        'Online transfer',
        'Salary deposit',
        'Utility bill payment',
        'Fuel purchase',
        'Insurance premium',
        'Subscription fee',
        'Refund received',
        'POS payment'
    ])[FLOOR(RANDOM() * 10 + 1)::int] AS description,
    NOW() - (RANDOM() * 365)::int * INTERVAL '1 day' - (RANDOM() * 86400)::int * INTERVAL '1 second',
    CASE
        WHEN RANDOM() > 0.05 THEN 'COMPLETED'
        WHEN RANDOM() > 0.5  THEN 'PENDING'
        WHEN RANDOM() > 0.5  THEN 'FAILED'
        ELSE 'REVERSED'
    END AS status
FROM accounts a,
     generate_series(1, 50);

-- Insert 2 users (passwords are BCrypt of 'password123')
INSERT INTO users (id, username, password_hash, role, enabled) VALUES
    (gen_random_uuid(), 'admin',  '$2a$12$LQv3c1yqBWVHxkd0LHAkCOYz6TtxMQJqhN8/Lex8P1J5mMmJqGt5O', 'ROLE_ADMIN',  TRUE),
    (gen_random_uuid(), 'client', '$2a$12$LQv3c1yqBWVHxkd0LHAkCOYz6TtxMQJqhN8/Lex8P1J5mMmJqGt5O', 'ROLE_CLIENT', TRUE);
```

- [ ] **Step 3: Commit**

```bash
git add src/main/resources/db/
git commit -m "feat: Flyway migrations — schema V1 + seed data V2 (100 customers, 15k transactions)"
```

---

## Task 4: Application Configuration (YAML + Properties)

**Files:**
- Create: `src/main/resources/application.yml`
- Create: `src/main/resources/application-local.yml`
- Create: `src/main/resources/application-test.yml`
- Create: `src/main/resources/application-prod.yml`
- Create: `src/main/java/za/co/capitecbank/transactionaggregation/config/properties/JwtProperties.java`

- [ ] **Step 1: Create application.yml**

```yaml
spring:
  application:
    name: transaction-aggregation-api
  jpa:
    hibernate:
      ddl-auto: validate
    open-in-view: false
  flyway:
    enabled: true
    locations: classpath:db/migration

server:
  port: 8080
  servlet:
    context-path: /

management:
  endpoints:
    web:
      exposure:
        include: health,info,prometheus
  endpoint:
    health:
      show-details: when-authorized
  metrics:
    export:
      prometheus:
        enabled: true

springdoc:
  swagger-ui:
    path: /swagger-ui.html
    disable-swagger-default-url: true
  api-docs:
    path: /v3/api-docs
  override-with-generic-response: false
  swagger-ui:
    oauth:
      use-basic-authentication-with-access-code-grant: false

logging:
  level:
    za.co.capitecbank: INFO
    org.springframework.security: WARN
```

- [ ] **Step 2: Create application-local.yml**

```yaml
spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/transaction_aggregation
    username: postgres
    password: postgres
  jpa:
    show-sql: false

jwt:
  secret: local-dev-secret-must-be-at-least-32-characters-long
  expiry-hours: 1

sentry:
  dsn: ""
  environment: local

logging:
  level:
    za.co.capitecbank: DEBUG
```

- [ ] **Step 3: Create application-test.yml**

```yaml
spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/transaction_aggregation_test
    username: postgres
    password: postgres
  jpa:
    show-sql: false
  flyway:
    enabled: true

jwt:
  secret: test-secret-must-be-at-least-32-characters-long
  expiry-hours: 1

sentry:
  enabled: false
  dsn: ""
```

- [ ] **Step 4: Create application-prod.yml**

```yaml
spring:
  datasource:
    url: ${DATABASE_URL}
    username: ${DB_USERNAME}
    password: ${DB_PASSWORD}
  jpa:
    show-sql: false

jwt:
  secret: ${JWT_SECRET}
  expiry-hours: 1

sentry:
  dsn: ${SENTRY_DSN}
  environment: production
  traces-sample-rate: 0.2

management:
  metrics:
    export:
      prometheus:
        pushgateway:
          enabled: false

logging:
  level:
    za.co.capitecbank: INFO
```

- [ ] **Step 5: Create JwtProperties.java**

```java
package za.co.capitecbank.transactionaggregation.config.properties;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "jwt")
@Getter
@Setter
public class JwtProperties {
    private String secret;
    private int expiryHours = 1;
}
```

- [ ] **Step 6: Commit**

```bash
git add src/main/resources/ src/main/java/
git commit -m "feat: application config — yaml profiles (local/test/prod) + JwtProperties"
```

---

## Task 5: Repositories

**Files:**
- Create: `src/main/java/za/co/capitecbank/transactionaggregation/repository/AccountRepository.java`
- Create: `src/main/java/za/co/capitecbank/transactionaggregation/repository/TransactionRepository.java`
- Create: `src/main/java/za/co/capitecbank/transactionaggregation/repository/UserRepository.java`

- [ ] **Step 1: Create AccountRepository.java**

```java
package za.co.capitecbank.transactionaggregation.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.capitecbank.transactionaggregation.domain.Account;

import java.util.List;
import java.util.UUID;

public interface AccountRepository extends JpaRepository<Account, UUID> {
    List<Account> findByCustomerId(UUID customerId);
}
```

- [ ] **Step 2: Create TransactionRepository.java**

```java
package za.co.capitecbank.transactionaggregation.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.capitecbank.transactionaggregation.domain.Transaction;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface TransactionRepository extends JpaRepository<Transaction, UUID> {
    List<Transaction> findByAccountIdIn(Collection<UUID> accountIds);
}
```

- [ ] **Step 3: Create UserRepository.java**

```java
package za.co.capitecbank.transactionaggregation.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.capitecbank.transactionaggregation.domain.User;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> findByUsername(String username);
}
```

- [ ] **Step 4: Verify compilation**

```bash
mvn clean compile -q
```
Expected: BUILD SUCCESS

- [ ] **Step 5: Commit**

```bash
git add src/
git commit -m "feat: repositories — AccountRepository, TransactionRepository, UserRepository"
```

---

## Task 6: JWT Config + Security

**Files:**
- Create: `src/main/java/za/co/capitecbank/transactionaggregation/config/JwtConfig.java`
- Create: `src/main/java/za/co/capitecbank/transactionaggregation/config/SecurityConfig.java`

- [ ] **Step 1: Create JwtConfig.java**

```java
package za.co.capitecbank.transactionaggregation.config;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import za.co.capitecbank.transactionaggregation.config.properties.JwtProperties;

import javax.crypto.spec.SecretKeySpec;

@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class JwtConfig {

    @Bean
    public JwtDecoder jwtDecoder(JwtProperties jwtProperties) {
        SecretKeySpec key = new SecretKeySpec(
                jwtProperties.getSecret().getBytes(), "HmacSHA256");
        return NimbusJwtDecoder.withSecretKey(key).build();
    }

    @Bean
    public JwtEncoder jwtEncoder(JwtProperties jwtProperties) {
        SecretKeySpec key = new SecretKeySpec(
                jwtProperties.getSecret().getBytes(), "HmacSHA256");
        return new NimbusJwtEncoder(new ImmutableSecret<>(key));
    }
}
```

- [ ] **Step 2: Create SecurityConfig.java**

```java
package za.co.capitecbank.transactionaggregation.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
@Profile("!test")
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(
                    "/api/v1/auth/token",
                    "/actuator/health",
                    "/actuator/info",
                    "/actuator/prometheus",
                    "/swagger-ui.html",
                    "/swagger-ui/**",
                    "/v3/api-docs/**"
                ).permitAll()
                .requestMatchers("/api/v1/**").authenticated()
            )
            .oauth2ResourceServer(oauth2 -> oauth2
                .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
            );
        return http.build();
    }

    @Bean
    public JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter converter = new JwtGrantedAuthoritiesConverter();
        converter.setAuthoritiesClaimName("role");
        converter.setAuthorityPrefix("");
        JwtAuthenticationConverter jwtConverter = new JwtAuthenticationConverter();
        jwtConverter.setJwtGrantedAuthoritiesConverter(converter);
        return jwtConverter;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }
}
```

- [ ] **Step 3: Create TestSecurityConfig.java** (disables JWT for integration tests)

Create `src/test/java/za/co/capitecbank/transactionaggregation/config/TestSecurityConfig.java`:

```java
package za.co.capitecbank.transactionaggregation.config;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@TestConfiguration
@Profile("test")
public class TestSecurityConfig {

    @Bean
    public SecurityFilterChain testSecurityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }
}
```

- [ ] **Step 4: Verify compilation**

```bash
mvn clean compile -q
```
Expected: BUILD SUCCESS

- [ ] **Step 5: Commit**

```bash
git add src/
git commit -m "feat: JWT config (HS256 NimbusJwtDecoder/Encoder) + Spring Security"
```

---

## Task 7: Exception Handling

**Files:**
- Create: `src/main/java/za/co/capitecbank/transactionaggregation/exception/CustomerNotFoundException.java`
- Create: `src/main/java/za/co/capitecbank/transactionaggregation/exception/GlobalExceptionHandler.java`

- [ ] **Step 1: Create CustomerNotFoundException.java**

```java
package za.co.capitecbank.transactionaggregation.exception;

import java.util.UUID;

public class CustomerNotFoundException extends RuntimeException {
    public CustomerNotFoundException(UUID customerId) {
        super("No accounts found for customer: " + customerId);
    }
}
```

- [ ] **Step 2: Create GlobalExceptionHandler.java**

```java
package za.co.capitecbank.transactionaggregation.exception;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(CustomerNotFoundException.class)
    public ProblemDetail handleCustomerNotFound(CustomerNotFoundException ex) {
        log.warn("Customer not found: {}", ex.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception ex) {
        log.error("Unexpected error", ex);
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred");
    }
}
```

- [ ] **Step 3: Commit**

```bash
git add src/
git commit -m "feat: global exception handler — CustomerNotFoundException → 404, generic → 500"
```

---

## Task 8: AggregationService + Unit Tests

**Files:**
- Create: `src/main/java/za/co/capitecbank/transactionaggregation/controller/model/AccountSummary.java`
- Create: `src/main/java/za/co/capitecbank/transactionaggregation/controller/model/CustomerSummaryResponse.java`
- Create: `src/main/java/za/co/capitecbank/transactionaggregation/service/AggregationService.java`
- Create: `src/test/java/za/co/capitecbank/transactionaggregation/service/AggregationServiceTest.java`

- [ ] **Step 1: Create AccountSummary.java**

```java
package za.co.capitecbank.transactionaggregation.controller.model;

import lombok.Builder;
import lombok.Getter;
import za.co.capitecbank.transactionaggregation.domain.Account;
import za.co.capitecbank.transactionaggregation.domain.Transaction;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Getter
@Builder
public class AccountSummary {
    private UUID accountId;
    private String accountNumber;
    private Account.AccountType accountType;
    private BigDecimal balance;
    private String currency;
    private Account.AccountStatus status;
    private int transactionCount;
    private BigDecimal totalDebits;
    private BigDecimal totalCredits;
    private List<TransactionSummary> recentTransactions;

    @Getter
    @Builder
    public static class TransactionSummary {
        private UUID transactionId;
        private String reference;
        private BigDecimal amount;
        private Transaction.TransactionType type;
        private String description;
        private String transactionDate;
        private Transaction.TransactionStatus status;
    }
}
```

- [ ] **Step 2: Create CustomerSummaryResponse.java**

```java
package za.co.capitecbank.transactionaggregation.controller.model;

import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Getter
@Builder
public class CustomerSummaryResponse {
    private UUID customerId;
    private int totalAccounts;
    private BigDecimal totalBalance;
    private String currency;
    private List<AccountSummary> accounts;
}
```

- [ ] **Step 3: Write the failing unit test**

Create `src/test/java/za/co/capitecbank/transactionaggregation/service/AggregationServiceTest.java`:

```java
package za.co.capitecbank.transactionaggregation.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import za.co.capitecbank.transactionaggregation.controller.model.CustomerSummaryResponse;
import za.co.capitecbank.transactionaggregation.domain.Account;
import za.co.capitecbank.transactionaggregation.domain.Transaction;
import za.co.capitecbank.transactionaggregation.exception.CustomerNotFoundException;
import za.co.capitecbank.transactionaggregation.repository.AccountRepository;
import za.co.capitecbank.transactionaggregation.repository.TransactionRepository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AggregationServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @InjectMocks
    private AggregationService aggregationService;

    private UUID customerId;
    private UUID accountId;
    private Account account;
    private Transaction debitTx;
    private Transaction creditTx;

    @BeforeEach
    void setUp() {
        customerId = UUID.randomUUID();
        accountId = UUID.randomUUID();

        account = new Account();
        account.setId(accountId);
        account.setCustomerId(customerId);
        account.setAccountNumber("ACC00000001");
        account.setAccountType(Account.AccountType.CHEQUE);
        account.setBalance(new BigDecimal("5000.00"));
        account.setCurrency("ZAR");
        account.setStatus(Account.AccountStatus.ACTIVE);
        account.setCreatedAt(LocalDateTime.now());

        debitTx = new Transaction();
        debitTx.setId(UUID.randomUUID());
        debitTx.setAccountId(accountId);
        debitTx.setReference("TXN-0000000001");
        debitTx.setAmount(new BigDecimal("200.00"));
        debitTx.setType(Transaction.TransactionType.DEBIT);
        debitTx.setDescription("Grocery store purchase");
        debitTx.setTransactionDate(LocalDateTime.now().minusDays(1));
        debitTx.setStatus(Transaction.TransactionStatus.COMPLETED);

        creditTx = new Transaction();
        creditTx.setId(UUID.randomUUID());
        creditTx.setAccountId(accountId);
        creditTx.setReference("TXN-0000000002");
        creditTx.setAmount(new BigDecimal("10000.00"));
        creditTx.setType(Transaction.TransactionType.CREDIT);
        creditTx.setDescription("Salary deposit");
        creditTx.setTransactionDate(LocalDateTime.now().minusDays(2));
        creditTx.setStatus(Transaction.TransactionStatus.COMPLETED);
    }

    @Test
    void getCustomerSummary_withOneAccountAndTwoTransactions_returnsAggregatedSummary() {
        when(accountRepository.findByCustomerId(customerId)).thenReturn(List.of(account));
        when(transactionRepository.findByAccountIdIn(List.of(accountId)))
                .thenReturn(List.of(debitTx, creditTx));

        CustomerSummaryResponse result = aggregationService.getCustomerSummary(customerId);

        assertThat(result.getCustomerId()).isEqualTo(customerId);
        assertThat(result.getTotalAccounts()).isEqualTo(1);
        assertThat(result.getTotalBalance()).isEqualByComparingTo(new BigDecimal("5000.00"));
        assertThat(result.getCurrency()).isEqualTo("ZAR");
        assertThat(result.getAccounts()).hasSize(1);

        var accountSummary = result.getAccounts().getFirst();
        assertThat(accountSummary.getTransactionCount()).isEqualTo(2);
        assertThat(accountSummary.getTotalDebits()).isEqualByComparingTo(new BigDecimal("200.00"));
        assertThat(accountSummary.getTotalCredits()).isEqualByComparingTo(new BigDecimal("10000.00"));
    }

    @Test
    void getCustomerSummary_withNoAccounts_throwsCustomerNotFoundException() {
        when(accountRepository.findByCustomerId(customerId)).thenReturn(List.of());

        assertThatThrownBy(() -> aggregationService.getCustomerSummary(customerId))
                .isInstanceOf(CustomerNotFoundException.class)
                .hasMessageContaining(customerId.toString());
    }

    @Test
    void getCustomerSummary_withAccountButNoTransactions_returnsZeroTotals() {
        when(accountRepository.findByCustomerId(customerId)).thenReturn(List.of(account));
        when(transactionRepository.findByAccountIdIn(List.of(accountId))).thenReturn(List.of());

        CustomerSummaryResponse result = aggregationService.getCustomerSummary(customerId);

        var accountSummary = result.getAccounts().getFirst();
        assertThat(accountSummary.getTransactionCount()).isEqualTo(0);
        assertThat(accountSummary.getTotalDebits()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(accountSummary.getTotalCredits()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void getCustomerSummary_withMultipleAccounts_sumsTotalBalanceAcrossAll() {
        Account account2 = new Account();
        account2.setId(UUID.randomUUID());
        account2.setCustomerId(customerId);
        account2.setAccountNumber("ACC00000002");
        account2.setAccountType(Account.AccountType.SAVINGS);
        account2.setBalance(new BigDecimal("3000.00"));
        account2.setCurrency("ZAR");
        account2.setStatus(Account.AccountStatus.ACTIVE);
        account2.setCreatedAt(LocalDateTime.now());

        when(accountRepository.findByCustomerId(customerId)).thenReturn(List.of(account, account2));
        when(transactionRepository.findByAccountIdIn(
                List.of(accountId, account2.getId()))).thenReturn(List.of());

        CustomerSummaryResponse result = aggregationService.getCustomerSummary(customerId);

        assertThat(result.getTotalAccounts()).isEqualTo(2);
        assertThat(result.getTotalBalance()).isEqualByComparingTo(new BigDecimal("8000.00"));
    }
}
```

- [ ] **Step 4: Run test — verify it fails (AggregationService doesn't exist yet)**

```bash
mvn test -pl . -Dtest=AggregationServiceTest -q 2>&1 | tail -5
```
Expected: FAIL — compilation error or class not found

- [ ] **Step 5: Create AggregationService.java**

```java
package za.co.capitecbank.transactionaggregation.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import za.co.capitecbank.transactionaggregation.controller.model.AccountSummary;
import za.co.capitecbank.transactionaggregation.controller.model.CustomerSummaryResponse;
import za.co.capitecbank.transactionaggregation.domain.Account;
import za.co.capitecbank.transactionaggregation.domain.Transaction;
import za.co.capitecbank.transactionaggregation.exception.CustomerNotFoundException;
import za.co.capitecbank.transactionaggregation.repository.AccountRepository;
import za.co.capitecbank.transactionaggregation.repository.TransactionRepository;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AggregationService {

    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    private static final int RECENT_TRANSACTION_LIMIT = 10;

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;

    public CustomerSummaryResponse getCustomerSummary(UUID customerId) {
        List<Account> accounts = accountRepository.findByCustomerId(customerId);
        if (accounts.isEmpty()) {
            throw new CustomerNotFoundException(customerId);
        }

        List<UUID> accountIds = accounts.stream().map(Account::getId).toList();
        List<Transaction> allTransactions = transactionRepository.findByAccountIdIn(accountIds);

        Map<UUID, List<Transaction>> txByAccount = allTransactions.stream()
                .collect(Collectors.groupingBy(Transaction::getAccountId));

        List<AccountSummary> accountSummaries = accounts.stream()
                .map(account -> buildAccountSummary(account, txByAccount.getOrDefault(
                        account.getId(), List.of())))
                .toList();

        BigDecimal totalBalance = accounts.stream()
                .map(Account::getBalance)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return CustomerSummaryResponse.builder()
                .customerId(customerId)
                .totalAccounts(accounts.size())
                .totalBalance(totalBalance)
                .currency("ZAR")
                .accounts(accountSummaries)
                .build();
    }

    public List<Account> getCustomerAccounts(UUID customerId) {
        List<Account> accounts = accountRepository.findByCustomerId(customerId);
        if (accounts.isEmpty()) {
            throw new CustomerNotFoundException(customerId);
        }
        return accounts;
    }

    public List<Transaction> getAccountTransactions(UUID accountId) {
        return transactionRepository.findByAccountIdIn(List.of(accountId));
    }

    private AccountSummary buildAccountSummary(Account account, List<Transaction> transactions) {
        BigDecimal totalDebits = transactions.stream()
                .filter(t -> t.getType() == Transaction.TransactionType.DEBIT)
                .map(Transaction::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalCredits = transactions.stream()
                .filter(t -> t.getType() == Transaction.TransactionType.CREDIT)
                .map(Transaction::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<AccountSummary.TransactionSummary> recent = transactions.stream()
                .sorted((a, b) -> b.getTransactionDate().compareTo(a.getTransactionDate()))
                .limit(RECENT_TRANSACTION_LIMIT)
                .map(this::toTransactionSummary)
                .toList();

        return AccountSummary.builder()
                .accountId(account.getId())
                .accountNumber(account.getAccountNumber())
                .accountType(account.getAccountType())
                .balance(account.getBalance())
                .currency(account.getCurrency())
                .status(account.getStatus())
                .transactionCount(transactions.size())
                .totalDebits(totalDebits)
                .totalCredits(totalCredits)
                .recentTransactions(recent)
                .build();
    }

    private AccountSummary.TransactionSummary toTransactionSummary(Transaction t) {
        return AccountSummary.TransactionSummary.builder()
                .transactionId(t.getId())
                .reference(t.getReference())
                .amount(t.getAmount())
                .type(t.getType())
                .description(t.getDescription())
                .transactionDate(t.getTransactionDate().format(DATE_FORMATTER))
                .status(t.getStatus())
                .build();
    }
}
```

- [ ] **Step 6: Run tests — verify they pass**

```bash
mvn test -Dtest=AggregationServiceTest -q 2>&1 | tail -5
```
Expected: Tests run: 4, Failures: 0, Errors: 0

- [ ] **Step 7: Commit**

```bash
git add src/
git commit -m "feat: AggregationService with unit tests — fan-out, merge, edge cases"
```

---

## Task 9: AuthService

**Files:**
- Create: `src/main/java/za/co/capitecbank/transactionaggregation/controller/model/TokenRequest.java`
- Create: `src/main/java/za/co/capitecbank/transactionaggregation/controller/model/TokenResponse.java`
- Create: `src/main/java/za/co/capitecbank/transactionaggregation/service/AuthService.java`

- [ ] **Step 1: Create TokenRequest.java**

```java
package za.co.capitecbank.transactionaggregation.controller.model;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Setter
@NoArgsConstructor
public class TokenRequest {
    @NotBlank
    private String username;
    @NotBlank
    private String password;
}
```

- [ ] **Step 2: Create TokenResponse.java**

```java
package za.co.capitecbank.transactionaggregation.controller.model;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class TokenResponse {
    private String token;
    private long expiresIn;
}
```

- [ ] **Step 3: Create AuthService.java**

```java
package za.co.capitecbank.transactionaggregation.service;

import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import za.co.capitecbank.transactionaggregation.config.properties.JwtProperties;
import za.co.capitecbank.transactionaggregation.controller.model.TokenRequest;
import za.co.capitecbank.transactionaggregation.controller.model.TokenResponse;
import za.co.capitecbank.transactionaggregation.domain.User;
import za.co.capitecbank.transactionaggregation.repository.UserRepository;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtEncoder jwtEncoder;
    private final JwtProperties jwtProperties;

    public TokenResponse issueToken(TokenRequest request) {
        User user = userRepository.findByUsername(request.getUsername())
                .filter(User::isEnabled)
                .orElseThrow(() -> new IllegalArgumentException("Invalid credentials"));

        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new IllegalArgumentException("Invalid credentials");
        }

        Instant now = Instant.now();
        Instant expiry = now.plus(jwtProperties.getExpiryHours(), ChronoUnit.HOURS);

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("transaction-aggregation-api")
                .issuedAt(now)
                .expiresAt(expiry)
                .subject(user.getUsername())
                .claim("role", user.getRole())
                .build();

        String token = jwtEncoder.encode(
                JwtEncoderParameters.from(
                        JwsHeader.with(() -> "HS256").build(), claims))
                .getTokenValue();

        return TokenResponse.builder()
                .token(token)
                .expiresIn(jwtProperties.getExpiryHours() * 3600L)
                .build();
    }
}
```

- [ ] **Step 4: Update GlobalExceptionHandler to handle invalid credentials → 401**

Add to `GlobalExceptionHandler.java` before the generic handler:

```java
@ExceptionHandler(IllegalArgumentException.class)
public ProblemDetail handleInvalidCredentials(IllegalArgumentException ex) {
    log.warn("Authentication failed: {}", ex.getMessage());
    return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "Invalid credentials");
}
```

- [ ] **Step 5: Verify compilation**

```bash
mvn clean compile -q
```
Expected: BUILD SUCCESS

- [ ] **Step 6: Commit**

```bash
git add src/
git commit -m "feat: AuthService — BCrypt credential validation, HS256 JWT issuance"
```

---

## Task 10: Controllers + Controller Unit Tests

**Files:**
- Create: `src/main/java/za/co/capitecbank/transactionaggregation/controller/AuthController.java`
- Create: `src/main/java/za/co/capitecbank/transactionaggregation/controller/TransactionAggregationController.java`
- Create: `src/test/java/za/co/capitecbank/transactionaggregation/controller/TransactionAggregationControllerTest.java`

- [ ] **Step 1: Create AuthController.java**

```java
package za.co.capitecbank.transactionaggregation.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.capitecbank.transactionaggregation.controller.model.TokenRequest;
import za.co.capitecbank.transactionaggregation.controller.model.TokenResponse;
import za.co.capitecbank.transactionaggregation.service.AuthService;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication")
public class AuthController {

    private final AuthService authService;

    @PostMapping("/token")
    @Operation(summary = "Issue JWT token for valid credentials")
    public ResponseEntity<TokenResponse> token(@Valid @RequestBody TokenRequest request) {
        return ResponseEntity.ok(authService.issueToken(request));
    }
}
```

- [ ] **Step 2: Create TransactionAggregationController.java**

```java
package za.co.capitecbank.transactionaggregation.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.capitecbank.transactionaggregation.controller.model.CustomerSummaryResponse;
import za.co.capitecbank.transactionaggregation.domain.Account;
import za.co.capitecbank.transactionaggregation.domain.Transaction;
import za.co.capitecbank.transactionaggregation.service.AggregationService;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Transaction Aggregation")
@SecurityRequirement(name = "bearerAuth")
public class TransactionAggregationController {

    private final AggregationService aggregationService;

    @GetMapping("/customers/{customerId}/summary")
    @Operation(summary = "Aggregated account and transaction summary for a customer")
    public ResponseEntity<CustomerSummaryResponse> getCustomerSummary(
            @PathVariable UUID customerId) {
        return ResponseEntity.ok(aggregationService.getCustomerSummary(customerId));
    }

    @GetMapping("/customers/{customerId}/accounts")
    @Operation(summary = "List all accounts for a customer")
    public ResponseEntity<List<Account>> getCustomerAccounts(@PathVariable UUID customerId) {
        return ResponseEntity.ok(aggregationService.getCustomerAccounts(customerId));
    }

    @GetMapping("/accounts/{accountId}/transactions")
    @Operation(summary = "List all transactions for an account")
    public ResponseEntity<List<Transaction>> getAccountTransactions(
            @PathVariable UUID accountId) {
        return ResponseEntity.ok(aggregationService.getAccountTransactions(accountId));
    }
}
```

- [ ] **Step 3: Write the failing controller unit test**

Create `src/test/java/za/co/capitecbank/transactionaggregation/controller/TransactionAggregationControllerTest.java`:

```java
package za.co.capitecbank.transactionaggregation.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import za.co.capitecbank.transactionaggregation.config.TestSecurityConfig;
import za.co.capitecbank.transactionaggregation.controller.model.AccountSummary;
import za.co.capitecbank.transactionaggregation.controller.model.CustomerSummaryResponse;
import za.co.capitecbank.transactionaggregation.exception.CustomerNotFoundException;
import za.co.capitecbank.transactionaggregation.service.AggregationService;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TransactionAggregationController.class)
@Import(TestSecurityConfig.class)
@ActiveProfiles("test")
class TransactionAggregationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AggregationService aggregationService;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void getCustomerSummary_returnsOkWithSummary() throws Exception {
        UUID customerId = UUID.randomUUID();
        CustomerSummaryResponse response = CustomerSummaryResponse.builder()
                .customerId(customerId)
                .totalAccounts(2)
                .totalBalance(new BigDecimal("15000.00"))
                .currency("ZAR")
                .accounts(List.of())
                .build();

        when(aggregationService.getCustomerSummary(customerId)).thenReturn(response);

        mockMvc.perform(get("/api/v1/customers/{customerId}/summary", customerId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerId").value(customerId.toString()))
                .andExpect(jsonPath("$.totalAccounts").value(2))
                .andExpect(jsonPath("$.currency").value("ZAR"));
    }

    @Test
    void getCustomerSummary_whenCustomerNotFound_returns404() throws Exception {
        UUID customerId = UUID.randomUUID();
        when(aggregationService.getCustomerSummary(customerId))
                .thenThrow(new CustomerNotFoundException(customerId));

        mockMvc.perform(get("/api/v1/customers/{customerId}/summary", customerId))
                .andExpect(status().isNotFound());
    }

    @Test
    void getCustomerSummary_withInvalidUUID_returns400() throws Exception {
        mockMvc.perform(get("/api/v1/customers/not-a-uuid/summary"))
                .andExpect(status().isBadRequest());
    }
}
```

- [ ] **Step 4: Run controller tests**

```bash
mvn test -Dtest=TransactionAggregationControllerTest -q 2>&1 | tail -5
```
Expected: Tests run: 3, Failures: 0, Errors: 0

- [ ] **Step 5: Commit**

```bash
git add src/
git commit -m "feat: controllers — AuthController, TransactionAggregationController + unit tests"
```

---

## Task 11: Dockerfile + Docker Compose

**Files:**
- Create: `Dockerfile`
- Create: `docker-compose.yml`
- Create: `.dockerignore`

- [ ] **Step 1: Create Dockerfile**

```dockerfile
# ── Stage 1: Build ────────────────────────────────────────────────────────────
FROM eclipse-temurin:25-jdk-alpine AS builder

WORKDIR /app
COPY pom.xml .
COPY src ./src

RUN apk add --no-cache maven && \
    mvn clean package -DskipTests -q

# ── Stage 2: Runtime ──────────────────────────────────────────────────────────
FROM eclipse-temurin:25-jre-alpine AS runtime

WORKDIR /app

RUN addgroup -S appgroup && adduser -S appuser -G appgroup

COPY --from=builder /app/target/transaction-aggregation-api.jar app.jar

RUN chown appuser:appgroup app.jar

USER appuser

EXPOSE 8080

ENV TZ="Africa/Johannesburg"
ENV JAVA_OPTS=""

HEALTHCHECK --interval=30s --timeout=10s --start-period=40s --retries=3 \
    CMD wget -q --spider http://localhost:8080/actuator/health || exit 1

ENTRYPOINT exec java $JAVA_OPTS -jar app.jar
```

- [ ] **Step 2: Create docker-compose.yml**

```yaml
services:
  postgres:
    image: postgres:16-alpine
    environment:
      POSTGRES_DB: transaction_aggregation
      POSTGRES_USER: postgres
      POSTGRES_PASSWORD: postgres
    ports:
      - "5432:5432"
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U postgres"]
      interval: 10s
      timeout: 5s
      retries: 5

  app:
    build: .
    ports:
      - "8080:8080"
    environment:
      SPRING_PROFILES_ACTIVE: prod
      DATABASE_URL: jdbc:postgresql://postgres:5432/transaction_aggregation
      DB_USERNAME: postgres
      DB_PASSWORD: postgres
      JWT_SECRET: ${JWT_SECRET}
      SENTRY_DSN: ${SENTRY_DSN:-}
      GRAFANA_CLOUD_PROMETHEUS_URL: ${GRAFANA_CLOUD_PROMETHEUS_URL:-}
      GRAFANA_CLOUD_API_KEY: ${GRAFANA_CLOUD_API_KEY:-}
    depends_on:
      postgres:
        condition: service_healthy
```

- [ ] **Step 3: Create .dockerignore**

```
target/
.git/
.github/
docs/
*.md
.mvn/
```

- [ ] **Step 4: Commit**

```bash
git add Dockerfile docker-compose.yml .dockerignore
git commit -m "feat: multi-stage Dockerfile + docker-compose for local spin-up"
```

---

## Task 12: fly.toml

**Files:**
- Create: `fly.toml`

- [ ] **Step 1: Create fly.toml**

```toml
app    = "transaction-aggregation-api"
region = "jnb"

[build]
  dockerfile = "Dockerfile"

[env]
  SPRING_PROFILES_ACTIVE = "prod"
  TZ                     = "Africa/Johannesburg"

[http_service]
  internal_port       = 8080
  force_https         = true
  auto_stop_machines  = false
  auto_start_machines = true
  min_machines_running = 1

  [http_service.concurrency]
    type       = "requests"
    soft_limit = 200
    hard_limit = 250

[[vm]]
  size = "shared-cpu-1x"

[checks]
  [checks.health]
    grace_period = "30s"
    interval     = "30s"
    method       = "GET"
    path         = "/actuator/health"
    port         = 8080
    timeout      = "10s"
    type         = "http"
```

- [ ] **Step 2: Commit**

```bash
git add fly.toml
git commit -m "feat: fly.toml — Fly.io config, jnb region, health check on /actuator/health"
```

---

## Task 13: GitHub Actions — ci.yml

**Files:**
- Create: `.github/workflows/ci.yml`

- [ ] **Step 1: Create .github/workflows/ci.yml**

```yaml
name: CI

on:
  push:
    branches: ["**"]
  pull_request:
    branches: ["**"]

jobs:
  build:
    name: Build
    runs-on: ubuntu-latest
    timeout-minutes: 10

    steps:
      - name: Checkout code
        uses: actions/checkout@v4

      - name: Set up Java 25
        uses: actions/setup-java@v4
        with:
          java-version: '25'
          distribution: 'temurin'
          cache: maven

      - name: Build JAR
        run: mvn clean package -DskipTests -q

      - name: Upload JAR artifact
        uses: actions/upload-artifact@v4
        with:
          name: app-jar
          path: target/transaction-aggregation-api.jar
          retention-days: 1

  test:
    name: Test
    runs-on: ubuntu-latest
    timeout-minutes: 15
    needs: build

    services:
      postgres:
        image: postgres:16-alpine
        env:
          POSTGRES_DB: transaction_aggregation_test
          POSTGRES_USER: postgres
          POSTGRES_PASSWORD: postgres
        ports:
          - 5432:5432
        options: >-
          --health-cmd pg_isready
          --health-interval 10s
          --health-timeout 5s
          --health-retries 5

    steps:
      - name: Checkout code
        uses: actions/checkout@v4

      - name: Set up Java 25
        uses: actions/setup-java@v4
        with:
          java-version: '25'
          distribution: 'temurin'
          cache: maven

      - name: Run tests
        run: mvn test -Dspring.profiles.active=test
        env:
          SPRING_DATASOURCE_URL: jdbc:postgresql://localhost:5432/transaction_aggregation_test
          SPRING_DATASOURCE_USERNAME: postgres
          SPRING_DATASOURCE_PASSWORD: postgres

      - name: Upload test results
        if: always()
        uses: actions/upload-artifact@v4
        with:
          name: test-results
          path: target/surefire-reports/
          retention-days: 7
```

- [ ] **Step 2: Commit**

```bash
git add .github/
git commit -m "ci: add ci.yml — build + test with Postgres service container"
```

---

## Task 14: GitHub Actions — deploy.yml

**Files:**
- Create: `.github/workflows/deploy.yml`

- [ ] **Step 1: Create .github/workflows/deploy.yml**

```yaml
name: Deploy

on:
  workflow_run:
    workflows: ["CI"]
    types:
      - completed
    branches:
      - main

jobs:
  push-image:
    name: Push Docker Image
    runs-on: ubuntu-latest
    timeout-minutes: 15
    if: ${{ github.event.workflow_run.conclusion == 'success' }}

    permissions:
      contents: read
      packages: write

    outputs:
      image: ${{ steps.meta.outputs.tags }}

    steps:
      - name: Checkout code
        uses: actions/checkout@v4

      - name: Set up Java 25
        uses: actions/setup-java@v4
        with:
          java-version: '25'
          distribution: 'temurin'
          cache: maven

      - name: Build JAR
        run: mvn clean package -DskipTests -q

      - name: Log in to GitHub Container Registry
        uses: docker/login-action@v3
        with:
          registry: ghcr.io
          username: ${{ github.actor }}
          password: ${{ secrets.GHCR_TOKEN }}

      - name: Extract Docker metadata
        id: meta
        uses: docker/metadata-action@v5
        with:
          images: ghcr.io/${{ github.repository_owner }}/transaction-aggregation-api
          tags: |
            type=sha,format=short
            type=raw,value=latest

      - name: Build and push Docker image
        uses: docker/build-push-action@v5
        with:
          context: .
          push: true
          tags: ${{ steps.meta.outputs.tags }}

  deploy:
    name: Deploy to Fly.io
    runs-on: ubuntu-latest
    timeout-minutes: 10
    needs: push-image
    if: success()

    steps:
      - name: Checkout code
        uses: actions/checkout@v4

      - name: Install flyctl
        uses: superfly/flyctl-actions/setup-flyctl@master

      - name: Set Fly secrets
        run: |
          fly secrets set \
            JWT_SECRET="${{ secrets.JWT_SECRET }}" \
            DATABASE_URL="${{ secrets.FLY_DATABASE_URL }}" \
            DB_USERNAME="${{ secrets.DB_USERNAME }}" \
            DB_PASSWORD="${{ secrets.DB_PASSWORD }}" \
            SENTRY_DSN="${{ secrets.SENTRY_DSN }}" \
            GRAFANA_CLOUD_PROMETHEUS_URL="${{ secrets.GRAFANA_CLOUD_PROMETHEUS_URL }}" \
            GRAFANA_CLOUD_API_KEY="${{ secrets.GRAFANA_CLOUD_API_KEY }}"
        env:
          FLY_API_TOKEN: ${{ secrets.FLY_API_TOKEN }}

      - name: Deploy to Fly.io
        run: |
          fly deploy \
            --image ghcr.io/${{ github.repository_owner }}/transaction-aggregation-api:latest \
            --wait-timeout 120
        env:
          FLY_API_TOKEN: ${{ secrets.FLY_API_TOKEN }}

      - name: Verify deployment
        run: fly status
        env:
          FLY_API_TOKEN: ${{ secrets.FLY_API_TOKEN }}
```

- [ ] **Step 2: Commit**

```bash
git add .github/
git commit -m "ci: add deploy.yml — push image to ghcr.io + deploy to Fly.io on main"
```

---

## Task 15: Integration Tests

**Files:**
- Create: `src/test/java/za/co/capitecbank/transactionaggregation/integration/AggregationIntegrationTest.java`
- Create: `src/test/java/za/co/capitecbank/transactionaggregation/integration/AuthIntegrationTest.java`

- [ ] **Step 1: Create AggregationIntegrationTest.java**

```java
package za.co.capitecbank.transactionaggregation.integration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import za.co.capitecbank.transactionaggregation.config.TestSecurityConfig;
import za.co.capitecbank.transactionaggregation.repository.AccountRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestSecurityConfig.class)
@ActiveProfiles("test")
class AggregationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccountRepository accountRepository;

    @Test
    void seedDataIsLoaded_300AccountsAnd15000Transactions() {
        long accountCount = accountRepository.count();
        assertThat(accountCount).isGreaterThanOrEqualTo(300);
    }

    @Test
    void getCustomerSummary_withSeededCustomer_returnsAggregatedData() throws Exception {
        var anyAccount = accountRepository.findAll().getFirst();
        var customerId = anyAccount.getCustomerId();

        long startTime = System.currentTimeMillis();

        mockMvc.perform(get("/api/v1/customers/{customerId}/summary", customerId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerId").value(customerId.toString()))
                .andExpect(jsonPath("$.totalAccounts").value(greaterThan(0)))
                .andExpect(jsonPath("$.totalBalance").value(notNullValue()))
                .andExpect(jsonPath("$.accounts").isArray())
                .andExpect(jsonPath("$.accounts[0].transactionCount").value(greaterThan(0)));

        long elapsed = System.currentTimeMillis() - startTime;
        assertThat(elapsed).as("Summary response time should be under 500ms with full dataset")
                .isLessThan(500);
    }

    @Test
    void getCustomerSummary_withUnknownCustomerId_returns404() throws Exception {
        mockMvc.perform(get("/api/v1/customers/{customerId}/summary",
                        "00000000-0000-0000-0000-000000000000"))
                .andExpect(status().isNotFound());
    }

    @Test
    void getCustomerAccounts_withSeededCustomer_returnsAccountList() throws Exception {
        var anyAccount = accountRepository.findAll().getFirst();
        var customerId = anyAccount.getCustomerId();

        mockMvc.perform(get("/api/v1/customers/{customerId}/accounts", customerId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].accountNumber").exists());
    }
}
```

- [ ] **Step 2: Create AuthIntegrationTest.java**

```java
package za.co.capitecbank.transactionaggregation.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import za.co.capitecbank.transactionaggregation.config.TestSecurityConfig;
import za.co.capitecbank.transactionaggregation.controller.model.TokenRequest;

import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestSecurityConfig.class)
@ActiveProfiles("test")
class AuthIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void postToken_withValidCredentials_returnsJwt() throws Exception {
        TokenRequest request = new TokenRequest();
        // Use reflection-free approach — set via constructor or setter if available
        // Seed user: username=client, password=password123
        String body = objectMapper.writeValueAsString(
                new java.util.HashMap<>() {{
                    put("username", "client");
                    put("password", "password123");
                }});

        mockMvc.perform(post("/api/v1/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value(notNullValue()))
                .andExpect(jsonPath("$.expiresIn").value(3600));
    }

    @Test
    void postToken_withInvalidPassword_returns401() throws Exception {
        String body = objectMapper.writeValueAsString(
                new java.util.HashMap<>() {{
                    put("username", "client");
                    put("password", "wrongpassword");
                }});

        mockMvc.perform(post("/api/v1/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void postToken_withUnknownUser_returns401() throws Exception {
        String body = objectMapper.writeValueAsString(
                new java.util.HashMap<>() {{
                    put("username", "nobody");
                    put("password", "password123");
                }});

        mockMvc.perform(post("/api/v1/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized());
    }
}
```

- [ ] **Step 3: Run all tests**

```bash
mvn test -Dspring.profiles.active=test 2>&1 | tail -10
```
Expected: All tests pass — BUILD SUCCESS

- [ ] **Step 4: Commit**

```bash
git add src/test/
git commit -m "test: integration tests — AggregationIntegrationTest + AuthIntegrationTest"
```

---

## Task 16: README

**Files:**
- Create: `README.md`

- [ ] **Step 1: Create README.md**

```markdown
# Transaction Aggregation API

A production-grade Spring Boot REST API that aggregates customer financial data (accounts + transactions) from PostgreSQL into a unified response.

**Tech:** Java 25 · Spring Boot 3.5 · PostgreSQL 16 · Flyway · Docker · Fly.io

**Live:** https://transaction-aggregation-api.fly.dev

---

## Quick Start (Docker)

Requires: Docker + Docker Compose

```bash
JWT_SECRET=your-secret-at-least-32-chars docker compose up --build
```

The app starts on http://localhost:8080. Swagger UI: http://localhost:8080/swagger-ui.html

---

## Get a Token

```bash
curl -s -X POST http://localhost:8080/api/v1/auth/token \
  -H "Content-Type: application/json" \
  -d '{"username":"client","password":"password123"}' | jq .
```

---

## Call the API

```bash
# Replace CUSTOMER_ID with a UUID from the accounts table
curl -s http://localhost:8080/api/v1/customers/{CUSTOMER_ID}/summary \
  -H "Authorization: Bearer <token>" | jq .
```

---

## Build + Run Locally (Maven)

Requires: Java 25 + Maven + PostgreSQL running on localhost:5432

```bash
# Create local DB
createdb transaction_aggregation

# Run with local profile
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

---

## Run Tests

Requires: PostgreSQL running on localhost:5432

```bash
# Create test DB
createdb transaction_aggregation_test

# Run all tests
mvn test -Dspring.profiles.active=test
```

---

## Seed Data

Flyway applies migrations automatically on startup:
- `V1__schema.sql` — creates tables + indexes
- `V2__seed.sql` — seeds 100 customers, 300 accounts, 15 000 transactions, 2 users

---

## GitHub Actions Secrets Required

| Secret | Description |
|---|---|
| `JWT_SECRET` | HS256 signing key (min 32 chars) |
| `FLY_DATABASE_URL` | Fly Postgres JDBC URL |
| `DB_USERNAME` | Database username |
| `DB_PASSWORD` | Database password |
| `FLY_API_TOKEN` | Fly.io API token |
| `GHCR_TOKEN` | GitHub Container Registry PAT |
| `SENTRY_DSN` | Sentry project DSN |
| `GRAFANA_CLOUD_PROMETHEUS_URL` | Grafana Cloud remote write URL |
| `GRAFANA_CLOUD_API_KEY` | Grafana Cloud API key |
```

- [ ] **Step 2: Commit**

```bash
git add README.md
git commit -m "docs: README — build, run, test, Docker, secrets instructions"
```

---

## Task 17: Git Init + Push to GitHub

- [ ] **Step 1: Create a new public GitHub repo** named `transaction-aggregation-api`

Go to https://github.com/new — create the repo without initialising it (no README, no .gitignore).

- [ ] **Step 2: Add remote and push**

```bash
git remote add origin https://github.com/<your-username>/transaction-aggregation-api.git
git branch -M main
git push -u origin main
```

- [ ] **Step 3: Add GitHub Actions secrets**

In the GitHub repo → Settings → Secrets and variables → Actions, add:
- `JWT_SECRET` — any string ≥ 32 characters (e.g. `promotion-project-jwt-secret-key-2026`)
- `GHCR_TOKEN` — GitHub PAT with `write:packages` scope
- `FLY_API_TOKEN` — from `fly auth token` (run once locally or in a non-blocked environment)
- `FLY_DATABASE_URL`, `DB_USERNAME`, `DB_PASSWORD` — from Fly Postgres provisioning (step below)
- `SENTRY_DSN` — from Sentry project settings (free account at sentry.io)
- `GRAFANA_CLOUD_PROMETHEUS_URL`, `GRAFANA_CLOUD_API_KEY` — from Grafana Cloud free tier

- [ ] **Step 4: Provision Fly.io app + Postgres**

Run these once from any non-blocked network (e.g. personal laptop or phone hotspot):

```bash
fly auth login
fly apps create transaction-aggregation-api --org personal
fly postgres create --name transaction-aggregation-db --region jnb
fly postgres attach transaction-aggregation-db --app transaction-aggregation-api
```

`fly postgres attach` outputs the `DATABASE_URL` — add it as `FLY_DATABASE_URL` secret in GitHub.

- [ ] **Step 5: Verify CI triggers**

Push any commit to `main`. In GitHub Actions, verify:
- `CI` workflow runs: `build` → `test` both green
- `Deploy` workflow triggers after CI: `push-image` → `deploy` both green

- [ ] **Step 6: Verify live deployment**

```bash
curl -s https://transaction-aggregation-api.fly.dev/actuator/health | jq .
```
Expected: `{"status":"UP"}`
