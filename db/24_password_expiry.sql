-- ==========================================
-- MODULE: CONFIGURABLE PASSWORD EXPIRY
-- Depends on: 01_init.sql (users), 07_supervisor_role.sql (business_settings)
-- ==========================================

-- When a password was last set. Backfilled to created_at for existing rows
-- (the best available proxy for "password never changed since account
-- creation"), and defaulted to now() so every future INSERT/UPDATE that
-- doesn't set it explicitly still gets a sane value.
ALTER TABLE users ADD COLUMN password_changed_at TIMESTAMP WITH TIME ZONE;
UPDATE users SET password_changed_at = created_at WHERE password_changed_at IS NULL;
ALTER TABLE users ALTER COLUMN password_changed_at SET NOT NULL;
ALTER TABLE users ALTER COLUMN password_changed_at SET DEFAULT now();

-- 0 = disabled (default, so every existing deployment is unaffected until an
-- ADMIN opts in via Platform > Business Settings). Enforced at login
-- (User.java): once password_changed_at is older than this many days, the
-- user gets a restricted token that can only call change_password - see
-- InterceptingFilter's forced-password-change gate.
INSERT INTO business_settings (setting_key, setting_value) VALUES
    ('password_expiry_days', '0');
