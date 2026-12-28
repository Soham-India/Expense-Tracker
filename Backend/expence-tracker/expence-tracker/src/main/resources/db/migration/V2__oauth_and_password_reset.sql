-- =====================================================================
-- Google sign-in + forgot/reset password
-- =====================================================================

-- Accounts created through Google have no password until one is set via reset.
ALTER TABLE users ALTER COLUMN password_hash DROP NOT NULL;

-- Google's stable account id ("sub"). Emails can change; this cannot.
ALTER TABLE users ADD COLUMN google_sub VARCHAR(255) UNIQUE;

-- True once ownership of the address was proven (Google sign-in or a
-- completed email reset). Registration alone does not prove it.
ALTER TABLE users ADD COLUMN email_verified BOOLEAN NOT NULL DEFAULT FALSE;

-- Embedded in every JWT; incrementing it signs out all existing sessions.
ALTER TABLE users ADD COLUMN token_version INTEGER NOT NULL DEFAULT 0;

-- Only a SHA-256 hash is stored, so a database leak exposes no usable links.
CREATE TABLE password_reset_tokens (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash      VARCHAR(64) NOT NULL UNIQUE,
    expires_at      TIMESTAMPTZ NOT NULL,
    used_at         TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_password_reset_tokens_user_created
    ON password_reset_tokens (user_id, created_at);
