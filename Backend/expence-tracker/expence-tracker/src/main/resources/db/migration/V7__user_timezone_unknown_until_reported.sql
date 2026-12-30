-- M9: NULL means "not known yet" and is treated as UTC. The app fills it in from the
-- browser on the next visit, so accounts created before V6 are corrected automatically.
-- A user who deliberately chooses UTC in Settings keeps it.
ALTER TABLE users ALTER COLUMN timezone DROP DEFAULT;
ALTER TABLE users ALTER COLUMN timezone DROP NOT NULL;
UPDATE users SET timezone = NULL WHERE timezone = 'UTC';
