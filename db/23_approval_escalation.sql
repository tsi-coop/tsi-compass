-- ==========================================
-- MODULE: TICKET/CHANGE APPROVAL ESCALATION
-- Depends on: 07_supervisor_role.sql (business_settings, approval_status)
-- ==========================================

-- Ticket/change approval is scoped to the immediate supervisor only (not the
-- whole manager chain above a USER - see Supervisor.java's
-- approvalScopeUserIds). This setting is the escalation valve: once a
-- ticket/change has sat PENDING this many days, the next manager up also
-- gains visibility/authority over it, so a request doesn't stall forever
-- behind an absent direct supervisor. Read by Supervisor.approvalEscalationDays,
-- which defaults to 2 even if this row is missing.
INSERT INTO business_settings (setting_key, setting_value) VALUES
    ('approval_escalation_days', '2');
