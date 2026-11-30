-- ==========================================
-- MODULE: MESSAGE GROUP ATTACHMENTS
-- Depends on: 26_message_groups.sql (group_messages)
-- ==========================================

-- Same shape as ticket_attachments/change_request_attachments
-- (14_ticket_attachments.sql) - base64-in/base64-out file storage, one
-- attachment per message (a message with a file and no text is just a
-- message whose body happens to be empty).
CREATE TABLE group_message_attachments (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    message_id      UUID NOT NULL REFERENCES group_messages(id) ON DELETE CASCADE,
    file_name       VARCHAR(255) NOT NULL,
    file_path       TEXT NOT NULL,
    sha256_checksum VARCHAR(64) NOT NULL,
    uploaded_by     UUID REFERENCES users(id) ON DELETE SET NULL,
    uploaded_at     TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_group_message_attachments_message ON group_message_attachments(message_id);

-- A message's body was NOT NULL - still is, but a file-only post now sends
-- an empty string rather than requiring filler text (see
-- MessageGroups.postGroupMessage's relaxed body/file_data validation).
