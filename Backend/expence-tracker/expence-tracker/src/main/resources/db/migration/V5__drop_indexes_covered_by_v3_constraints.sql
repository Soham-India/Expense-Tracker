-- E10: V3 added UNIQUE (user_id, id) and an index on split_participants
-- (user_id, person_id). They already serve every lookup by user, and the
-- people foreign key, so these older indexes only add write cost.
DROP INDEX IF EXISTS idx_people_user;
DROP INDEX IF EXISTS idx_split_groups_user;
DROP INDEX IF EXISTS idx_split_participants_person;
