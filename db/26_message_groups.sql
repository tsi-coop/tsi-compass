-- ==========================================
-- MODULE: MESSAGE GROUPS
-- Depends on: 01_init.sql (users, role_permissions)
-- ==========================================

-- Admin-defined bundles of specific users (not roles - distinct from the
-- team/role routing in 25_ticket_team_routing.sql). "All Group" is the one
-- is_default=true row every user is implicitly a member of and can't leave.
CREATE TABLE message_groups (
    id         UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    name       VARCHAR(100) NOT NULL UNIQUE,
    is_active  BOOLEAN NOT NULL DEFAULT TRUE,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE message_group_members (
    group_id UUID NOT NULL REFERENCES message_groups(id) ON DELETE CASCADE,
    user_id  UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    PRIMARY KEY (group_id, user_id)
);
CREATE INDEX idx_message_group_members_user ON message_group_members(user_id);

-- Plain-text, append-only (v1: no edit/delete/attachments/threading - see
-- the helpdesk plan's "Buildable v1" scope for Message Groups).
CREATE TABLE group_messages (
    id         UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    group_id   UUID NOT NULL REFERENCES message_groups(id) ON DELETE CASCADE,
    sender_id  UUID REFERENCES users(id) ON DELETE SET NULL,
    body       TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_group_messages_group ON group_messages(group_id, created_at);

-- Seed "All Group" and backfill every existing user into it.
INSERT INTO message_groups (name, is_default) VALUES ('All Group', true);
INSERT INTO message_group_members (group_id, user_id)
SELECT (SELECT id FROM message_groups WHERE is_default = true), id FROM users;

-- role_permissions: every internal, human-facing role can use the feature
-- (WRITE - posting is core to it, not an elevated privilege). VENDOR is
-- excluded: InterceptingFilter already restricts vendor tokens to the
-- vendor-portal service only, so a VENDOR could never reach this service
-- anyway (same reasoning as excluding VENDOR from password expiry in
-- 24_password_expiry.sql).
INSERT INTO role_permissions (role, module, permission_level) VALUES
('ADMIN',                  'messagegroups', 'ADMIN'),
('GRC_OFFICER',            'messagegroups', 'WRITE'),
('IT_STAFF',               'messagegroups', 'WRITE'),
('SUPERVISOR',             'messagegroups', 'WRITE'),
('USER',                   'messagegroups', 'WRITE'),
('ACCOUNTS_STAFF',         'messagegroups', 'WRITE'),
('DATA_CORRECTION_STAFF',  'messagegroups', 'WRITE'),
('VENDOR',                 'messagegroups', 'NONE');
