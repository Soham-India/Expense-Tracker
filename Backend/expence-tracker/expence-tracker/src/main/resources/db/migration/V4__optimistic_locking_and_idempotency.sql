-- =====================================================================
-- Optimistic locking version columns & request idempotency keys (E5)
-- =====================================================================

ALTER TABLE categories          ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE subcategories       ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE ideal_months        ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE ideal_transactions  ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE accounts            ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE actual_transactions ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE people              ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE split_groups        ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE split_expenses      ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE recurring_entries   ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

CREATE TABLE idempotency_keys (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id          UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    idempotency_key  VARCHAR(128) NOT NULL,
    method           VARCHAR(10) NOT NULL,
    path             VARCHAR(255) NOT NULL,
    request_hash     VARCHAR(64) NOT NULL,
    response_status  INTEGER NOT NULL,
    response_body    TEXT,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at       TIMESTAMPTZ NOT NULL DEFAULT (now() + interval '24 hours'),
    UNIQUE (user_id, idempotency_key)
);

CREATE INDEX idx_idempotency_keys_expires ON idempotency_keys(expires_at);
