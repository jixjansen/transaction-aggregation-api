CREATE EXTENSION IF NOT EXISTS "pgcrypto";

CREATE TABLE accounts (
    id              UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    customer_id     UUID           NOT NULL,
    account_number  VARCHAR(20)    NOT NULL UNIQUE,
    account_type    VARCHAR(10)    NOT NULL CHECK (account_type IN ('CHEQUE', 'SAVINGS', 'CREDIT')),
    balance         DECIMAL(19, 4) NOT NULL DEFAULT 0,
    currency        VARCHAR(3)     NOT NULL DEFAULT 'ZAR',
    status          VARCHAR(10)    NOT NULL CHECK (status IN ('ACTIVE', 'INACTIVE', 'SUSPENDED')),
    created_at      TIMESTAMP      NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_accounts_customer_id ON accounts (customer_id);

CREATE TABLE transactions (
    id               UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id       UUID           NOT NULL REFERENCES accounts (id),
    reference        VARCHAR(50)    NOT NULL UNIQUE,
    amount           DECIMAL(19, 4) NOT NULL,
    type             VARCHAR(6)     NOT NULL CHECK (type IN ('DEBIT', 'CREDIT')),
    description      VARCHAR(255)   NOT NULL,
    transaction_date TIMESTAMP      NOT NULL,
    status           VARCHAR(10)    NOT NULL CHECK (status IN ('PENDING', 'COMPLETED', 'FAILED', 'REVERSED'))
);

CREATE INDEX idx_transactions_account_id ON transactions (account_id);
CREATE INDEX idx_transactions_date       ON transactions (transaction_date);

CREATE TABLE users (
    id            UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    username      VARCHAR(50)  NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    role          VARCHAR(20)  NOT NULL,
    enabled       BOOLEAN      NOT NULL DEFAULT TRUE
);
