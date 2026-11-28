-- ==========================================
-- MODULE: TICKET TEAM ROUTING
-- Depends on: 01_init.sql (role_permissions, helpdesk_tickets),
--             06_ticket_categories.sql (ticket_categories),
--             22_vendor_portal.sql (users_role_check)
-- ==========================================

-- 1. New staff roles. Role names are hardcoded throughout the Java (e.g.
-- "IT_STAFF".equals(role)) and enforced by this CHECK constraint, not a
-- dynamically-manageable table - see the console's "+ Add Role" button,
-- which is a stub ("Custom roles are not supported in this version.").
-- Widened the same way SUPERVISOR/VENDOR were added before.
ALTER TABLE users DROP CONSTRAINT users_role_check;
ALTER TABLE users ADD CONSTRAINT users_role_check
    CHECK (role IN ('ADMIN','GRC_OFFICER','IT_STAFF','USER','SUPERVISOR','VENDOR','ACCOUNTS_STAFF','DATA_CORRECTION_STAFF'));

-- 2. Which team owns a category, and therefore which staff role's queue a
-- ticket in that category lands in (Operations.java's listTickets). 'IT' is
-- the default so every existing category - and every ticket already filed
-- under it - keeps going to IT_STAFF/GRC_OFFICER exactly as today.
ALTER TABLE ticket_categories ADD COLUMN owning_team VARCHAR(30) NOT NULL DEFAULT 'IT'
    CHECK (owning_team IN ('IT','ACCOUNTS','DATA_CORRECTION'));

-- 3. Seed role_permissions for the two new roles. Scoped to tickets only -
-- 'helpdesk' WRITE, everything else NONE - unlike IT_STAFF, which also has
-- 'operations' WRITE (Change Management/Asset Inventory/Vendor Register/
-- Software & Crypto Inventory) and 'incidents' WRITE. See
-- InterceptingFilter's OPS_HELPDESK_FUNCS for how ticket actions on the
-- "ops" service are gated by 'helpdesk' rather than 'operations', so this
-- grant doesn't also hand these roles the rest of IT Operations.
INSERT INTO role_permissions (role, module, permission_level) VALUES
('ACCOUNTS_STAFF', 'platform',     'NONE'),
('ACCOUNTS_STAFF', 'governance',   'NONE'),
('ACCOUNTS_STAFF', 'risks',        'NONE'),
('ACCOUNTS_STAFF', 'controls',     'NONE'),
('ACCOUNTS_STAFF', 'evidence',     'NONE'),
('ACCOUNTS_STAFF', 'operations',   'NONE'),
('ACCOUNTS_STAFF', 'incidents',    'NONE'),
('ACCOUNTS_STAFF', 'reports',      'NONE'),
('ACCOUNTS_STAFF', 'helpdesk',     'WRITE'),
('ACCOUNTS_STAFF', 'data',         'NONE'),
('ACCOUNTS_STAFF', 'supplychain',  'NONE'),
('ACCOUNTS_STAFF', 'vendorportal', 'NONE'),
('ACCOUNTS_STAFF', 'selfservice',  'NONE'),
('DATA_CORRECTION_STAFF', 'platform',     'NONE'),
('DATA_CORRECTION_STAFF', 'governance',   'NONE'),
('DATA_CORRECTION_STAFF', 'risks',        'NONE'),
('DATA_CORRECTION_STAFF', 'controls',     'NONE'),
('DATA_CORRECTION_STAFF', 'evidence',     'NONE'),
('DATA_CORRECTION_STAFF', 'operations',   'NONE'),
('DATA_CORRECTION_STAFF', 'incidents',    'NONE'),
('DATA_CORRECTION_STAFF', 'reports',      'NONE'),
('DATA_CORRECTION_STAFF', 'helpdesk',     'WRITE'),
('DATA_CORRECTION_STAFF', 'data',         'NONE'),
('DATA_CORRECTION_STAFF', 'supplychain',  'NONE'),
('DATA_CORRECTION_STAFF', 'vendorportal', 'NONE'),
('DATA_CORRECTION_STAFF', 'selfservice',  'NONE');
