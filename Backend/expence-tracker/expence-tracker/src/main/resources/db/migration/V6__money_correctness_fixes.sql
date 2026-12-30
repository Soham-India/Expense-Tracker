-- =====================================================================
-- Money correctness fixes (M2, M5, M9, M14):
--   * recurring_confirmations with unique (recurring_entry_id, confirmed_month)
--     and composite ownership FKs linking each confirmation to its posted entry
--   * settlements optimistic-locking version & updated_at for edit/delete
--   * per-user IANA timezone for date/month defaults and report cutoffs
-- =====================================================================

-- E7 support: parent composite unique keys for recurring_entries & ideal_transactions
ALTER TABLE recurring_entries  ADD CONSTRAINT uq_recurring_entries_user_id  UNIQUE (user_id, id);
ALTER TABLE ideal_transactions ADD CONSTRAINT uq_ideal_transactions_user_id UNIQUE (user_id, id);

-- M2 & M14: per-month confirmation history linked to the created transaction
CREATE TABLE recurring_confirmations (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id               UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    recurring_entry_id    UUID NOT NULL,
    confirmed_month       DATE NOT NULL,
    ideal_transaction_id  UUID,
    actual_transaction_id UUID,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_recurring_confirmations_template_month UNIQUE (recurring_entry_id, confirmed_month),
    CONSTRAINT fk_recurring_conf_user_template
        FOREIGN KEY (user_id, recurring_entry_id) REFERENCES recurring_entries(user_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_recurring_conf_user_ideal_txn
        FOREIGN KEY (user_id, ideal_transaction_id) REFERENCES ideal_transactions(user_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_recurring_conf_user_actual_txn
        FOREIGN KEY (user_id, actual_transaction_id) REFERENCES actual_transactions(user_id, id) ON DELETE CASCADE,
    CONSTRAINT chk_recurring_conf_single_domain CHECK (
        NOT (ideal_transaction_id IS NOT NULL AND actual_transaction_id IS NOT NULL)
    )
);

CREATE INDEX idx_recurring_conf_user_month ON recurring_confirmations(user_id, confirmed_month);
CREATE INDEX idx_recurring_conf_ideal_txn  ON recurring_confirmations(ideal_transaction_id);
CREATE INDEX idx_recurring_conf_actual_txn ON recurring_confirmations(actual_transaction_id);

-- Preserve previously confirmed latest month so existing templates cannot be double-confirmed
INSERT INTO recurring_confirmations (user_id, recurring_entry_id, confirmed_month)
SELECT user_id, id, date_trunc('month', last_confirmed_month)::date
FROM recurring_entries
WHERE last_confirmed_month IS NOT NULL
ON CONFLICT (recurring_entry_id, confirmed_month) DO NOTHING;

-- M5: optimistic locking & updated_at for editable settlements
ALTER TABLE settlements
    ADD COLUMN version    BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN updated_at TIMESTAMPTZ NOT NULL DEFAULT now();
UPDATE settlements SET updated_at = created_at;

-- M9: per-user timezone (IANA zone id, defaults to UTC for existing users)
ALTER TABLE users
    ADD COLUMN timezone VARCHAR(64) NOT NULL DEFAULT 'UTC';
