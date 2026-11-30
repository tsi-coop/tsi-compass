-- ==========================================
-- MODULE: DYNAMIC ROLES
-- Depends on: 01_init.sql (users, role_permissions),
--             06_ticket_categories.sql / 25_ticket_team_routing.sql (ticket_categories.owning_team)
-- Supersedes: the hardcoded role catalog duplicated across 01/03/07/22/25,
-- and 25_ticket_team_routing.sql's ACCOUNTS_STAFF/DATA_CORRECTION_STAFF.
-- That feature never went live, so this is a hard reset, not a data
-- migration - the two roles are dropped outright rather than preserved.
-- ==========================================

-- 1. Single source of truth for role codes. ticket_scope='ALL' means "sees
-- every category's tickets regardless of owner" (ADMIN, GRC_OFFICER only);
-- every other role is 'OWN_CATEGORY' - scoped to tickets whose category's
-- owning_role matches their own role (see Operations.java's listTickets).
CREATE TABLE roles (
    code         VARCHAR(50) PRIMARY KEY,
    label        VARCHAR(100) NOT NULL,
    description  TEXT,
    is_system    BOOLEAN NOT NULL DEFAULT FALSE,
    ticket_scope VARCHAR(20) NOT NULL DEFAULT 'OWN_CATEGORY'
                 CHECK (ticket_scope IN ('ALL','OWN_CATEGORY')),
    created_at   TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO roles (code, label, description, is_system, ticket_scope) VALUES
('ADMIN',       'Administrator', 'Full platform access; manages users, org structure, and all modules', TRUE, 'ALL'),
('GRC_OFFICER', 'GRC Officer',   'Manages governance, risk, controls and compliance across all GRC modules', TRUE, 'ALL'),
('IT_STAFF',    'IT Staff',      'Manages IT operations, incidents and helpdesk; no GRC module access', TRUE, 'OWN_CATEGORY'),
('SUPERVISOR',  'Manager',       'Business-side manager; provisions and manages their own team of employees and approves/rejects their tickets and change requests', TRUE, 'OWN_CATEGORY'),
('USER',        'Employee',      'Provisioned by an Admin or Manager; submits tickets/changes and completes attestations/training through the self-service portal only', TRUE, 'OWN_CATEGORY'),
('VENDOR',      'Vendor',        'Vendor contact; answers security questionnaires through the vendor portal only', TRUE, 'OWN_CATEGORY');

-- 2. Hard-drop ACCOUNTS_STAFF/DATA_CORRECTION_STAFF. Defensive UPDATE first
-- (expected to affect 0 rows in any real deployment - this feature isn't
-- live) so step 3's FK add cannot fail on an orphaned user row.
DELETE FROM role_permissions WHERE role IN ('ACCOUNTS_STAFF','DATA_CORRECTION_STAFF');
UPDATE users SET role = 'IT_STAFF' WHERE role IN ('ACCOUNTS_STAFF','DATA_CORRECTION_STAFF');

-- 3. Replace the manually-widened CHECK constraint with a real FK, so adding
-- a role is a row insert, not a migration.
ALTER TABLE users DROP CONSTRAINT users_role_check;
ALTER TABLE users ADD CONSTRAINT users_role_fkey FOREIGN KEY (role) REFERENCES roles(code);

-- 4. Collapse "team" into "role": a ticket category is owned directly by a
-- role code, not an indirect team enum translated back to a role in Java.
ALTER TABLE ticket_categories DROP CONSTRAINT ticket_categories_owning_team_check;
ALTER TABLE ticket_categories RENAME COLUMN owning_team TO owning_role;

-- Reassign every existing value to IT_STAFF: 'IT' per the direct migration,
-- and 'ACCOUNTS'/'DATA_CORRECTION' because those teams are being hard-dropped
-- and the column is NOT NULL - leaving a category unowned would silently
-- hide its tickets from every OWN_CATEGORY-scoped queue. IT_STAFF is the
-- only staff role guaranteed to exist and actually work tickets.
UPDATE ticket_categories SET owning_role = 'IT_STAFF' WHERE owning_role IN ('IT','ACCOUNTS','DATA_CORRECTION');

ALTER TABLE ticket_categories ALTER COLUMN owning_role SET DEFAULT 'IT_STAFF';
ALTER TABLE ticket_categories ADD CONSTRAINT ticket_categories_owning_role_fkey FOREIGN KEY (owning_role) REFERENCES roles(code);

-- 5. Defense in depth: role_permissions can't reference a nonexistent role
-- either. No delete-role feature exists yet, so this cascade is dormant
-- today; it just keeps the table consistent if one is added later.
ALTER TABLE role_permissions ADD CONSTRAINT role_permissions_role_fkey
    FOREIGN KEY (role) REFERENCES roles(code) ON DELETE CASCADE;
