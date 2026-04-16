-- Insert 300 accounts (3 per customer, 100 customers)
-- customer_ids are deterministic UUIDs derived from a series
INSERT INTO accounts (id, customer_id, account_number, account_type, balance, currency, status, created_at)
SELECT
    gen_random_uuid(),
    md5('customer-' || customer_num)::uuid                              AS customer_id,
    'ACC' || LPAD(((customer_num - 1) * 3 + account_offset)::text, 8, '0') AS account_number,
    CASE account_offset
        WHEN 1 THEN 'CHEQUE'
        WHEN 2 THEN 'SAVINGS'
        ELSE        'CREDIT'
    END                                                                  AS account_type,
    ROUND((RANDOM() * 50000 + 1000)::numeric, 4)                        AS balance,
    'ZAR'                                                                AS currency,
    CASE WHEN RANDOM() > 0.1 THEN 'ACTIVE' ELSE 'INACTIVE' END          AS status,
    NOW() - (RANDOM() * 730)::int * INTERVAL '1 day'                    AS created_at
FROM generate_series(1, 100) AS customer_num,
     generate_series(1, 3)   AS account_offset;

-- Insert ~50 transactions per account (15 000 total)
INSERT INTO transactions (id, account_id, reference, amount, type, description, transaction_date, status)
SELECT
    gen_random_uuid(),
    a.id                                                                   AS account_id,
    'TXN-' || LPAD(ROW_NUMBER() OVER ()::text, 10, '0')                   AS reference,
    ROUND((RANDOM() * 9900 + 100)::numeric, 4)                             AS amount,
    CASE WHEN RANDOM() > 0.4 THEN 'DEBIT' ELSE 'CREDIT' END               AS type,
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
    ])[FLOOR(RANDOM() * 10 + 1)::int]                                      AS description,
    NOW() - (RANDOM() * 365)::int * INTERVAL '1 day'
         - (RANDOM() * 86400)::int * INTERVAL '1 second'                   AS transaction_date,
    CASE
        WHEN RANDOM() > 0.05 THEN 'COMPLETED'
        WHEN RANDOM() > 0.50 THEN 'PENDING'
        WHEN RANDOM() > 0.50 THEN 'FAILED'
        ELSE 'REVERSED'
    END                                                                    AS status
FROM accounts a,
     generate_series(1, 50);

-- Insert 2 users (BCrypt of 'password123', cost factor 12)
INSERT INTO users (id, username, password_hash, role, enabled)
VALUES
    (gen_random_uuid(), 'admin',  '$2a$12$LQv3c1yqBWVHxkd0LHAkCOYz6TtxMQJqhN8/Lex8P1J5mMmJqGt5O', 'ROLE_ADMIN',  TRUE),
    (gen_random_uuid(), 'client', '$2a$12$LQv3c1yqBWVHxkd0LHAkCOYz6TtxMQJqhN8/Lex8P1J5mMmJqGt5O', 'ROLE_CLIENT', TRUE);
