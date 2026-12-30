-- =====================================================================
-- Ownership composite FKs (E7), index cleanup & missing FK indexes (E10),
-- SplitParticipant user ownership backfill, and dead settlement view
-- removal (E12).
-- =====================================================================

-- E12: Drop unused settlement ledger view & its standalone enum type.
DROP VIEW IF EXISTS v_settlement_ledger;
DROP TYPE IF EXISTS ledger_source_type;

-- E7 prep: repair any legacy row that set subcategory_id without category_id.
UPDATE ideal_transactions it
SET category_id = s.category_id
FROM subcategories s
WHERE it.subcategory_id = s.id AND it.category_id IS NULL;

UPDATE actual_transactions atx
SET category_id = s.category_id
FROM subcategories s
WHERE atx.subcategory_id = s.id AND atx.category_id IS NULL;

UPDATE recurring_entries r
SET category_id = s.category_id
FROM subcategories s
WHERE r.subcategory_id = s.id AND r.category_id IS NULL;

-- E7 prep: add user_id to split_participants and backfill from split_expenses.
ALTER TABLE split_participants ADD COLUMN user_id UUID;

UPDATE split_participants sp
SET user_id = se.user_id
FROM split_expenses se
WHERE sp.split_expense_id = se.id;

ALTER TABLE split_participants ALTER COLUMN user_id SET NOT NULL;

-- E7 safety gate: fail loudly (and roll back cleanly) if any cross-user or
-- cross-category reference already exists so no data is silently altered.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM ideal_transactions it
        JOIN ideal_months m ON m.id = it.month_id
        WHERE it.user_id <> m.user_id
    ) THEN
        RAISE EXCEPTION 'Cross-user ideal_transactions.month_id detected; fix data before migrating V3';
    END IF;

    IF EXISTS (
        SELECT 1 FROM ideal_transactions it
        JOIN categories c ON c.id = it.category_id
        WHERE it.user_id <> c.user_id
    ) OR EXISTS (
        SELECT 1 FROM ideal_transactions it
        JOIN subcategories s ON s.id = it.subcategory_id
        WHERE it.category_id IS DISTINCT FROM s.category_id
    ) THEN
        RAISE EXCEPTION 'Invalid category/subcategory ownership in ideal_transactions; fix data before migrating V3';
    END IF;

    IF EXISTS (
        SELECT 1 FROM actual_transactions a
        JOIN accounts acc ON acc.id = a.account_id
        WHERE a.user_id <> acc.user_id
    ) OR EXISTS (
        SELECT 1 FROM actual_transactions a
        JOIN accounts acc ON acc.id = a.transfer_to_account_id
        WHERE a.user_id <> acc.user_id
    ) OR EXISTS (
        SELECT 1 FROM actual_transactions a
        JOIN categories c ON c.id = a.category_id
        WHERE a.user_id <> c.user_id
    ) OR EXISTS (
        SELECT 1 FROM actual_transactions a
        JOIN subcategories s ON s.id = a.subcategory_id
        WHERE a.category_id IS DISTINCT FROM s.category_id
    ) THEN
        RAISE EXCEPTION 'Invalid account/category ownership in actual_transactions; fix data before migrating V3';
    END IF;

    IF EXISTS (
        SELECT 1 FROM group_members gm
        JOIN split_groups g ON g.id = gm.group_id
        WHERE gm.user_id <> g.user_id
    ) OR EXISTS (
        SELECT 1 FROM group_members gm
        JOIN people p ON p.id = gm.person_id
        WHERE gm.user_id <> p.user_id
    ) THEN
        RAISE EXCEPTION 'Cross-user group_members reference detected; fix data before migrating V3';
    END IF;

    IF EXISTS (
        SELECT 1 FROM split_expenses se
        JOIN split_groups g ON g.id = se.group_id
        WHERE se.user_id <> g.user_id
    ) OR EXISTS (
        SELECT 1 FROM split_expenses se
        JOIN people p ON p.id = se.created_by
        WHERE se.user_id <> p.user_id
    ) THEN
        RAISE EXCEPTION 'Cross-user split_expenses reference detected; fix data before migrating V3';
    END IF;

    IF EXISTS (
        SELECT 1 FROM split_participants sp
        JOIN people p ON p.id = sp.person_id
        WHERE sp.user_id <> p.user_id
    ) THEN
        RAISE EXCEPTION 'Cross-user split_participants.person_id detected; fix data before migrating V3';
    END IF;

    IF EXISTS (
        SELECT 1 FROM settlements s
        JOIN people p ON p.id = s.from_person_id
        WHERE s.user_id <> p.user_id
    ) OR EXISTS (
        SELECT 1 FROM settlements s
        JOIN people p ON p.id = s.to_person_id
        WHERE s.user_id <> p.user_id
    ) OR EXISTS (
        SELECT 1 FROM settlements s
        JOIN actual_transactions a ON a.id = s.actual_transaction_id
        WHERE s.user_id <> a.user_id
    ) THEN
        RAISE EXCEPTION 'Cross-user settlements reference detected; fix data before migrating V3';
    END IF;

    IF EXISTS (
        SELECT 1 FROM recurring_entries r
        JOIN categories c ON c.id = r.category_id
        WHERE r.user_id <> c.user_id
    ) OR EXISTS (
        SELECT 1 FROM recurring_entries r
        JOIN subcategories s ON s.id = r.subcategory_id
        WHERE r.category_id IS DISTINCT FROM s.category_id
    ) OR EXISTS (
        SELECT 1 FROM recurring_entries r
        JOIN accounts acc ON acc.id = r.account_id
        WHERE r.user_id <> acc.user_id
    ) THEN
        RAISE EXCEPTION 'Invalid ownership in recurring_entries; fix data before migrating V3';
    END IF;
END $$;

-- E7: Parent composite unique keys so child FKs can bind (user_id, target_id)
ALTER TABLE categories          ADD CONSTRAINT uq_categories_user_id          UNIQUE (user_id, id);
ALTER TABLE subcategories       ADD CONSTRAINT uq_subcategories_category_id   UNIQUE (category_id, id);
ALTER TABLE ideal_months        ADD CONSTRAINT uq_ideal_months_user_id        UNIQUE (user_id, id);
ALTER TABLE accounts            ADD CONSTRAINT uq_accounts_user_id            UNIQUE (user_id, id);
ALTER TABLE actual_transactions ADD CONSTRAINT uq_actual_transactions_user_id UNIQUE (user_id, id);
ALTER TABLE people              ADD CONSTRAINT uq_people_user_id              UNIQUE (user_id, id);
ALTER TABLE split_groups        ADD CONSTRAINT uq_split_groups_user_id        UNIQUE (user_id, id);
ALTER TABLE split_expenses      ADD CONSTRAINT uq_split_expenses_user_id      UNIQUE (user_id, id);

-- E7: Replace single-column FKs with ownership-enforcing composite FKs
ALTER TABLE ideal_transactions
    DROP CONSTRAINT ideal_transactions_month_id_fkey,
    DROP CONSTRAINT ideal_transactions_category_id_fkey,
    DROP CONSTRAINT ideal_transactions_subcategory_id_fkey,
    ADD CONSTRAINT fk_ideal_txn_user_month
        FOREIGN KEY (user_id, month_id) REFERENCES ideal_months(user_id, id) ON DELETE RESTRICT,
    ADD CONSTRAINT fk_ideal_txn_user_category
        FOREIGN KEY (user_id, category_id) REFERENCES categories(user_id, id) ON DELETE RESTRICT,
    ADD CONSTRAINT fk_ideal_txn_category_subcategory
        FOREIGN KEY (category_id, subcategory_id) REFERENCES subcategories(category_id, id) ON DELETE RESTRICT,
    ADD CONSTRAINT chk_ideal_txn_subcat_requires_cat
        CHECK (subcategory_id IS NULL OR category_id IS NOT NULL);

ALTER TABLE actual_transactions
    DROP CONSTRAINT actual_transactions_category_id_fkey,
    DROP CONSTRAINT actual_transactions_subcategory_id_fkey,
    DROP CONSTRAINT actual_transactions_account_id_fkey,
    DROP CONSTRAINT actual_transactions_transfer_to_account_id_fkey,
    ADD CONSTRAINT fk_actual_txn_user_category
        FOREIGN KEY (user_id, category_id) REFERENCES categories(user_id, id) ON DELETE RESTRICT,
    ADD CONSTRAINT fk_actual_txn_category_subcategory
        FOREIGN KEY (category_id, subcategory_id) REFERENCES subcategories(category_id, id) ON DELETE RESTRICT,
    ADD CONSTRAINT fk_actual_txn_user_account
        FOREIGN KEY (user_id, account_id) REFERENCES accounts(user_id, id) ON DELETE RESTRICT,
    ADD CONSTRAINT fk_actual_txn_user_transfer_account
        FOREIGN KEY (user_id, transfer_to_account_id) REFERENCES accounts(user_id, id) ON DELETE RESTRICT,
    ADD CONSTRAINT chk_actual_txn_subcat_requires_cat
        CHECK (subcategory_id IS NULL OR category_id IS NOT NULL);

ALTER TABLE group_members
    DROP CONSTRAINT group_members_group_id_fkey,
    DROP CONSTRAINT group_members_person_id_fkey,
    ADD CONSTRAINT fk_group_members_user_group
        FOREIGN KEY (user_id, group_id) REFERENCES split_groups(user_id, id) ON DELETE RESTRICT,
    ADD CONSTRAINT fk_group_members_user_person
        FOREIGN KEY (user_id, person_id) REFERENCES people(user_id, id) ON DELETE RESTRICT;

ALTER TABLE split_expenses
    DROP CONSTRAINT split_expenses_group_id_fkey,
    DROP CONSTRAINT split_expenses_created_by_fkey,
    ADD CONSTRAINT fk_split_expenses_user_group
        FOREIGN KEY (user_id, group_id) REFERENCES split_groups(user_id, id) ON DELETE RESTRICT,
    ADD CONSTRAINT fk_split_expenses_user_creator
        FOREIGN KEY (user_id, created_by) REFERENCES people(user_id, id) ON DELETE RESTRICT;

ALTER TABLE split_participants
    DROP CONSTRAINT split_participants_split_expense_id_fkey,
    DROP CONSTRAINT split_participants_person_id_fkey,
    ADD CONSTRAINT fk_split_participants_user
        FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE RESTRICT,
    ADD CONSTRAINT fk_split_participants_user_expense
        FOREIGN KEY (user_id, split_expense_id) REFERENCES split_expenses(user_id, id) ON DELETE CASCADE,
    ADD CONSTRAINT fk_split_participants_user_person
        FOREIGN KEY (user_id, person_id) REFERENCES people(user_id, id) ON DELETE RESTRICT;

ALTER TABLE settlements
    DROP CONSTRAINT settlements_from_person_id_fkey,
    DROP CONSTRAINT settlements_to_person_id_fkey,
    ADD CONSTRAINT fk_settlements_user_from_person
        FOREIGN KEY (user_id, from_person_id) REFERENCES people(user_id, id) ON DELETE RESTRICT,
    ADD CONSTRAINT fk_settlements_user_to_person
        FOREIGN KEY (user_id, to_person_id) REFERENCES people(user_id, id) ON DELETE RESTRICT;

-- PG 15+ supports partial-column ON DELETE SET NULL(actual_transaction_id),
-- keeping user_id NOT NULL while enforcing same-user ownership on link.
DO $$
BEGIN
    IF current_setting('server_version_num')::int >= 150000 THEN
        ALTER TABLE settlements
            DROP CONSTRAINT settlements_actual_transaction_id_fkey,
            ADD CONSTRAINT fk_settlements_user_actual_txn
                FOREIGN KEY (user_id, actual_transaction_id)
                REFERENCES actual_transactions(user_id, id)
                ON DELETE SET NULL (actual_transaction_id);
    END IF;
END $$;

ALTER TABLE recurring_entries
    DROP CONSTRAINT recurring_entries_category_id_fkey,
    DROP CONSTRAINT recurring_entries_subcategory_id_fkey,
    DROP CONSTRAINT recurring_entries_account_id_fkey,
    ADD CONSTRAINT fk_recurring_user_category
        FOREIGN KEY (user_id, category_id) REFERENCES categories(user_id, id) ON DELETE RESTRICT,
    ADD CONSTRAINT fk_recurring_category_subcategory
        FOREIGN KEY (category_id, subcategory_id) REFERENCES subcategories(category_id, id) ON DELETE RESTRICT,
    ADD CONSTRAINT fk_recurring_user_account
        FOREIGN KEY (user_id, account_id) REFERENCES accounts(user_id, id) ON DELETE RESTRICT,
    ADD CONSTRAINT chk_recurring_subcat_requires_cat
        CHECK (subcategory_id IS NULL OR category_id IS NOT NULL);

-- E10: Remove the 5 duplicate indexes already covered by UNIQUE constraints
DROP INDEX IF EXISTS idx_categories_user;
DROP INDEX IF EXISTS idx_subcategories_category;
DROP INDEX IF EXISTS idx_ideal_months_user;
DROP INDEX IF EXISTS idx_accounts_user;
DROP INDEX IF EXISTS idx_split_participants_expense;

-- E10: Add missing indexes on foreign keys & hot participant lookup path
CREATE INDEX idx_ideal_txn_subcategory            ON ideal_transactions(subcategory_id);
CREATE INDEX idx_actual_txn_subcategory           ON actual_transactions(subcategory_id);
CREATE INDEX idx_actual_txn_transfer_to_account   ON actual_transactions(transfer_to_account_id);
CREATE INDEX idx_split_expenses_created_by        ON split_expenses(created_by);
CREATE INDEX idx_split_participants_user_person   ON split_participants(user_id, person_id);
CREATE INDEX idx_settlements_actual_transaction   ON settlements(actual_transaction_id);
CREATE INDEX idx_recurring_entries_category       ON recurring_entries(category_id);
CREATE INDEX idx_recurring_entries_subcategory    ON recurring_entries(subcategory_id);
CREATE INDEX idx_recurring_entries_account        ON recurring_entries(account_id);
