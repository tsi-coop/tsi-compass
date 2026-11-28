# Helpdesk / Approval Fixes & Enhancements — Plan

Status: Draft
Date: 2026-11-28
Owner: TBD

This plan captures seven items reported against the self-service ticketing
and supervisor-approval flow. Each section has: the problem, where it lives
in the code today, and the proposed fix/approach.

---

## 1. Rejected tickets still reach the IT support queue — ✅ DONE

**Bug.** When a manager rejects a ticket, IT support still sees it in their
queue — the ticket doesn't visibly show as rejected to IT at all.

**Root cause.** `Operations.java` (helpdesk ticket listing, ~line 568) gates
the IT/GRC queue with:

```java
if ("IT_STAFF".equals(role) || "GRC_OFFICER".equals(role))
    where.append(" AND ht.approval_status != 'PENDING'");
```

The intent (per the comment above it) is "tickets awaiting approval are
invisible to IT until a Supervisor approves them." But the filter only
excludes `PENDING` — `REJECTED` also satisfies `!= 'PENDING'`, so rejected
tickets flow straight into the IT queue exactly like approved ones, with no
distinction in the UI.

**Fix — implemented 2026-11-28, revised 2026-11-28 after demo review.**

First pass: changed both filters (`Operations.java` ~line 137 for
`change_requests`, ~line 568 for `helpdesk_tickets`) from
`approval_status != 'PENDING'` to an explicit allow-list
`approval_status IN ('APPROVED','NOT_REQUIRED')`, hiding rejected
tickets/changes from IT/GRC/team queues entirely.

**That overcorrected.** Watching the demo video surfaced the real problem:
hiding a rejected ticket completely just trades one confusion for another
— IT support, the manager, and the employee all need to be able to find a
rejected ticket and see unambiguously that it's rejected, or a rejected
ticket just "disappears" and people wonder where it went (exactly what the
original bug report was reacting to, just from the other direction). The
actual fix needed both halves at once: **visible, but unmistakably
marked** — which the first pass only gave to the employee's own "My
Requests" list (it already had a `statusPill()` override; nothing else
did).

- Filters reverted to `approval_status != 'PENDING'` (`Operations.java`,
  both `listChanges` ~line 150 and `listTickets` ~line 591) — this was
  the *filter condition* from before the original bug report, which was
  never actually wrong; what was missing was the marking, not the
  visibility.
- Added a `statusPill()`-style override, so a ticket/change whose
  `approval_status` is `REJECTED` shows a red "Rejected" pill (with the
  rejection reason as a tooltip) **in place of** its own
  OPEN/IN_PROGRESS/SUBMITTED status — which `Supervisor.rejectTicket`/
  `rejectChange` never touch, so without this override a rejected item
  still reads as a normal, live request:
  - `web/console/operations-helpdesk.html` (IT/team queue table)
  - `web/console/operations-changes.html` (IT/GRC change queue table)
  - `web/selfservice/team-tickets.html` (manager's Team Requests — table
    rows **and** the detail panel's "Status" field for both tickets and
    changes; this page already had a separate "Approval" detail line from
    item 2, which stays as the place to see the timestamp + full reason)
  - `web/selfservice/index.html` (employee's own list) already had this
    from before this plan's work — confirmed unchanged, no fix needed
    there.
- Verified with `mvn -o clean compile` and live, redeployed, against the
  actual rejected ticket from the item 1 demo recording: both the IT
  Staff and the Manager demo accounts now see it with a clear red
  "Rejected" pill instead of either "No tickets found" (the
  over-corrected state) or an unmarked "Open" (the original bug).
- Still open: add a regression test (create a ticket requiring approval,
  reject it, assert it **does** appear in the `Operations`/`Supervisor`
  listings with `approval_status: REJECTED`, and is **not** returned when
  still `PENDING`).

---

## 2. Show approval time in the ticket list — ✅ DONE

**Request.** Ticket lists (self-service "My Tickets" and the operations
helpdesk queue) show `approval_status` and `rejection_reason` but not when
the approval/rejection happened.

**Current state.** `helpdesk_tickets.approved_at` already exists and is set
in `Supervisor.java` (`approveTicket` / `rejectTicket`:
`approved_at = now()`), but it is **not selected** by either listing query:
- `SelfService.java` ticket list query (~line 243–270)
- `Operations.java` ticket list query (~line 594–625)

**Fix — implemented 2026-11-28.**
- Added `TO_CHAR(... AT TIME ZONE 'UTC', ...) AS approved_at` (plus
  `approval_status`/`rejection_reason` wherever those were also missing)
  to every ticket/change-request listing query that lacked it:
  `SelfService.java` (`listMyTickets`, `listMyChanges`), `Supervisor.java`
  (`listTeamTickets`, `listTeamChanges` — the manager's Team Requests
  screen from the original complaint), `Operations.java` (IT/GRC ticket
  queue and change-request queue).
- Surfaced it in the UI: a new "Approved"/"Rejected"/"Pending approval"
  detail row (with timestamp, and rejection reason when applicable) in
  `web/selfservice/index.html` and `web/selfservice/team-tickets.html`'s
  detail panels, and in the "Detail"/"Update" modal on
  `web/console/operations-helpdesk.html` and `operations-changes.html`.
- Verified with `mvn -o compile` (clean) and a brace/paren balance check
  on the touched inline scripts.

---

## 3. Configurable password reset interval (30 / 60 / 90 days) — ✅ DONE

**Request.** Support enforcing a password reset every N days, configurable
per the values 30, 60, or 90.

**Current state.** There is no password-expiry concept in the schema today:
no `password_changed_at` column on `users`, and no related
`business_settings` key. `business_settings` (see `db/07_supervisor_role.sql`)
is already the key/value table used for toggles like
`require_supervisor_approval`, and `Platform.java` already exposes
`get_business_settings` / `save_business_settings` admin actions — this is
the natural place to add the new setting.

**Decision.** There was no self-service "change my own password" flow
at all in this app before this (only an unauthenticated forgot-password-
via-recovery-key flow, and an admin-driven reset) — so "force a reset at
login" needed a real design decision, confirmed with the stakeholder:
**hard block + a new self-service change-password screen**, not a soft
warning and not routing through the existing (awkward for this case)
recovery-key flow.

**Implemented 2026-11-28.**
- Migration `db/24_password_expiry.sql`: added
  `users.password_changed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now()`
  (backfilled to `created_at`), and seeded `business_settings`
  `password_expiry_days = '0'` (disabled by default). Applied to the dev
  DB.
- Set on every password write: `Platform.resetUserPassword` (admin reset)
  and `Operator.resetPasswordViaRecovery` (forgot-password flow) now also
  set `password_changed_at = now()`. Initial account creation
  (`Platform.provisionUser`, `Supervisor.provisionTeamUser`) relies on the
  column's `DEFAULT now()` at INSERT time — no code change needed there.
- `JWTUtil`: new `generateMustChangePasswordToken` (15-minute expiry,
  `type=MUST_CHANGE_PASSWORD` claim) and `isMustChangePasswordToken`,
  alongside the existing SYNC-token pattern.
- `User.login()`: now also selects `password_changed_at`; if
  `business_settings.password_expiry_days > 0` and that many days have
  passed, issues a restricted token instead of a normal one and returns
  `password_expired: true` — no session cookie, no permissions payload.
  **VENDOR is explicitly excluded**: `InterceptingFilter` already
  restricts vendor tokens to the vendor-portal service only, so a VENDOR
  could never reach `change_password` on the "user" service anyway, and
  vendor credentials already have their own admin-driven reset path
  (`Tprm.resetVendorUserPassword`) — enforcing expiry for VENDOR would
  mean punching a hole in that existing isolation boundary for no benefit.
- New self-service `User.changePassword` action (`_func: change_password`):
  requires `current_password` + `new_password`, verifies the current hash,
  updates `password_hash`/`password_changed_at`, and issues a fresh normal
  token + permissions — usable both to satisfy a forced expiry and
  (incidentally, not built out further) as a general voluntary
  password-change endpoint.
- `InterceptingFilter`: new forced-password-change gate — a
  `MUST_CHANGE_PASSWORD` token may only call `change_password`; every other
  `_func` gets a 403 with "Your password has expired."
- New `web/change-password.html` (current/new/confirm password form,
  styled like the existing `password-reset.html`), and `web/index.html`'s
  login handler now branches on `password_expired` to route here instead
  of the normal dashboard redirect.
- Admin UI: new "Password Expiry" row on `platform-business-settings.html`
  (dropdown: Off/30/60/90 days + Save), same pattern as the other two
  settings rows added for this plan.
- **Verified live**, not just compiled: rebuilt the WAR and Docker image,
  recreated the `tsi_compass_server` container on the new build, then
  exercised the full flow against it with a disposable test account
  (backdated `password_changed_at`, `password_expiry_days=30`) — confirmed
  `password_expired: true` on login, the restricted token being rejected
  on an unrelated function (403), rejection of a wrong current password,
  successful `change_password` issuing a working normal token, the old
  password no longer working, and a fresh login with the new password
  coming back non-expired. Settings restored to defaults afterward; the
  disposable test account could not be deleted (the audit-trail table
  blocks deletion of any user it references — a deliberate immutability
  control) and was left `SUSPENDED` instead.

---

## 4. Manager approval requests should go to the immediate supervisor only — ✅ DONE

**Bug/Request.** Every manager in the reporting chain above a USER is
notified of — and can act on — a pending ticket/change-request approval,
not just that user's direct manager.

**Root cause.** Explicit, documented design in `SelfService.java` (~line
206) and mirrored in `Supervisor.java`:

```java
// Every manager in the chain can approve (see Supervisor.java),
// so every manager in the chain is notified — not just the
// direct supervisor.
for (UUID managerId : managerChainIds(conn, selfId)) {
    Notification.emitToUser("TICKET_PENDING_APPROVAL", ...);
}
```

`Supervisor.java`'s `approveTicket`/`rejectTicket` also authorize any
manager in the downline chain (`managerChainIds` / downline array), not just
the immediate supervisor.

**Fix (needs a product decision — see Open Questions).** Two options:
- **A. Immediate-supervisor-only:** notify and authorize only
  `users.supervisor_id` directly above the requester. Add an escalation
  path (e.g., if unactioned after N days, escalate to the next manager up)
  so requests don't stall if a direct supervisor is unavailable.
- **B. Keep multi-level authorization, fix only notification noise:**
  continue to let any manager in the chain approve (useful for
  out-of-office coverage), but only *notify* the immediate supervisor by
  default, with higher managers seeing pending items in a dashboard rather
  than getting pinged.

**Decision: Option A**, confirmed by stakeholder.

**Implemented 2026-11-28.**
- `SelfService.java` (`createTicket`, `createChangeRequest`): notify only
  the direct `supervisorId` already looked up for the approval gate, not
  `managerChainIds(...)` — which is now dead code and was deleted
  (along with its now-unused `List`/`ArrayList` imports).
- `Supervisor.java`: added `directReportUserIds` (replaces
  `downlineUserIds` for approval scope — `supervisor_id = selfId` only) and
  `escalatedReportUserIds` (one level further down, for escalation only),
  plus `approvalEscalationDays` reading a new `business_settings` key.
  `listPendingTickets`, `approveTicket`, `rejectTicket`,
  `listPendingChanges`, `approveChange`, `rejectChange` all switched from
  the full-chain `downlineUserIds` to
  `(direct reports) OR (escalated reports AND pending past the threshold)`.
  `downlineUserIds` itself is untouched and still used by `listTeamTickets`
  /`listTeamChanges`/attachment listing — that's the separate, intentional
  "see my whole downline's tickets" team-visibility feature, not approval
  authorization, and was correctly left alone.
- **Escalation, as implemented:** visibility/authorization-only, computed
  on read (`created_at <= now() - N days`) — not a push notification at
  the N-day mark, since this app has no scheduler/cron infrastructure to
  fire one. The next manager up simply sees the item appear in their own
  Pending Approvals once it's old enough; no new alert fires at that
  moment. Flagged as a scope trade-off, not silently dropped.
- New `business_settings` key `approval_escalation_days` (migration
  `db/23_approval_escalation.sql`, default `2`), configurable by an Admin
  on `platform-business-settings.html` (new "Approval Escalation" row,
  number input 1–30 + Save), read by `Supervisor.approvalEscalationDays`
  (defaults to 2 if the row is missing or unparseable — same
  defensive-default pattern as `requireSupervisorApproval`).
- Verified with `mvn -o compile` (clean) and a brace/paren balance check
  on the touched inline scripts.

---

## 5. Route tickets to other teams (e.g. Accounts, Data Correction) — ✅ DONE

**Request.** Need a way to raise tickets to teams other than IT — e.g.
Accounts, Data Correction.

**Current state.** All helpdesk tickets land in one queue, visible only to
`IT_STAFF` / `GRC_OFFICER` (`Operations.java` ~line 568). `ticket_categories`
/ `ticket_subcategories` (`db/06_ticket_categories.sql`,
`db/10_ticket_subcategories.sql`) are admin-configurable labels only — they
don't drive routing or queue visibility, they're metadata on an IT ticket.

**Implemented 2026-11-28.** Shared taxonomy + `owning_team` tag, as
recommended — no separate category system per team.

- Migration `db/25_ticket_team_routing.sql`: widened `users_role_check` to
  add `ACCOUNTS_STAFF`/`DATA_CORRECTION_STAFF`; added
  `ticket_categories.owning_team` (`IT`/`ACCOUNTS`/`DATA_CORRECTION`,
  default `IT` — every existing category and ticket keeps going to
  IT_STAFF/GRC_OFFICER exactly as before); seeded `role_permissions` for
  the two new roles, scoped to `helpdesk: WRITE` only, `NONE` on every
  other module (not `IT_STAFF`'s broader `operations`/`incidents` grants).
- **A deeper fix this surfaced**: the "ops" service bundles ticket actions
  together with Change Management/Asset Inventory/Vendor Register/
  Software & Crypto Inventory under one `operations` role-permissions
  module, so there was no way to grant "tickets only" access at all — the
  new roles would have needed full `operations` access just to see their
  queue. Turned out `role_permissions` already has a `helpdesk` module,
  seeded at the same level as `operations` for every existing role since
  `01_init.sql` (and already assumed by `rbac.js`'s client-side nav
  mapping!) but never actually wired into the server-side check —
  `InterceptingFilter.SERVICE_MODULE_MAP` only ever resolved the whole
  "ops" service to `operations`. Finished that separation:
  `InterceptingFilter` now resolves ticket-specific `_func`s
  (`list_tickets`, `add_ticket`, `update_ticket`, `delete_ticket`,
  `escalate_ticket`, `list_ticket_attachments`, `get_ticket_attachment`,
  `list_ticket_categories`, `list_ticket_subcategories`,
  `import_tickets`, `list_staff`) to the `helpdesk` module instead of
  `operations`. Safe for every pre-existing role (ADMIN, GRC_OFFICER,
  IT_STAFF, SUPERVISOR all already had matching `helpdesk`/`operations`
  levels) and lets the two new roles get ticket access without also
  getting the rest of IT Operations.
- `Operations.java`: new `STAFF_ROLE_TEAM` map (`IT_STAFF`→IT,
  `ACCOUNTS_STAFF`→ACCOUNTS, `DATA_CORRECTION_STAFF`→DATA_CORRECTION).
  `listTickets`'s filter generalized from the old
  `"IT_STAFF".equals(role) || "GRC_OFFICER".equals(role)` to: team-mapped
  roles see only their team's approved/not-required tickets;
  `GRC_OFFICER` keeps its original team-unrestricted oversight (sees every
  team, approval-status-filtered only); `ADMIN` stays fully unrestricted,
  unchanged. Added the missing `ticket_categories` join to the count
  query (it only joined `users` before). `listStaff` (the ticket
  "Assigned To" / asset "Owner" dropdown) now scopes to the caller's own
  team for the two new roles, leaving IT's `IT_STAFF`/`GRC_OFFICER`/`ADMIN`
  list unchanged for everyone else.
- `Platform.java`: `listTicketCategories`/`addTicketCategory`/
  `updateTicketCategory` now read/write `owning_team` (validated against
  the fixed team list), and the Roles & Permissions screen's `ROLES` array
  includes the two new roles so an admin can view/adjust their
  permissions like any other role.
- **Frontend**: `platform-ticket-categories.html` gained a "Team" column
  and a Team selector on the add/rename category modals.
  `platform-users.html` and `platform-roles.html` gained the two new
  roles in their dropdowns/labels. `operations-helpdesk.html` (confirmed:
  reused as-is, no new page) now relabels itself ("Accounts Tickets" /
  "Data Correction Tickets") and promotes its nav link out of the now-
  hidden "IT Operations" subnav for the two new roles, and filters its
  category dropdown to the caller's own team. **Employee/manager
  frontend: no changes**, confirmed — `new-ticket.html`'s existing
  category picker is all that's needed; routing is implied server-side
  and invisible to the employee; `team.html`/`approvals.html` are
  unaffected since approval happens before routing.
- **Verified live**: rebuilt and redeployed the dev container; created a
  disposable ACCOUNTS-owned category and one ticket per team, plus
  disposable `ACCOUNTS_STAFF`/`IT_STAFF` test accounts. Confirmed each
  role saw only its own team's ticket, `ACCOUNTS_STAFF` was 403'd on
  `list_assets` (operations:NONE), `list_staff` returned only each
  role's own team, and `IT_STAFF`'s staff list was unchanged
  (IT_STAFF/GRC_OFFICER/ADMIN). Caught and fixed a real bug in this pass:
  `Operations.java` has its own separate `listTicketCategories()` (for
  the console dropdowns, distinct from `Platform.java`'s admin-CRUD
  version) that wasn't returning `owning_team` at all — the frontend's
  category-dropdown team-filter would have silently done nothing. Fixed,
  rebuilt, redeployed, reverified. Test fixtures suspended/deactivated
  afterward (same audit-trail immutability as item 3 prevents outright
  deletion of a user once referenced by the audit log).

---

## 6. Message Groups — ✅ DONE

**Request, confirmed.** A WhatsApp-group-style feature: a "Message Group"
is a logical bundle of specific **users** (not roles, and not the same
concept as item 5's team/role routing — explicitly a separate structure).
Examples: "TN Group", "Coimbatore Group", "All Group" (a default group
every user belongs to). Admins define groups and assign members on the
Platform & Access screen; every logged-in user (employee, manager, admin)
gets a new root-level "Message Groups" menu listing the groups they belong
to; opening a group shows that group's message thread; new messages
trigger a notification, the same way ticket events do today.

**Current state.** `Notification.java` supports three recipient shapes
today: `emit` (any role matching `role_permissions`), `emitToRole` (a fixed
literal role), and `emitToUser` (one specific user) — no concept of an
admin-defined group of specific users. There is also no messaging/chat
table anywhere in the schema; this is new, not an extension of an existing
feature. Relevant precedent to build on:
- `web/console/platform.html` is the existing "Platform & Access" shell
  with a subnav of admin screens (`platform-users.html`,
  `platform-roles.html`, …) — a new `platform-message-groups.html` subnav
  item is where group CRUD + member assignment belongs, same pattern as
  `platform-ticket-categories.html`.
- `web/selfservice/index.html` (~line 71–77) has the root nav shown to
  employees/managers (`My Requests`, `Team Requests`, `Approvals`, `My
  Team`, …, toggled per-role via JS). A new unconditional `Message Groups`
  entry goes here, and the equivalent console shell gets the same
  top-level entry (not nested under Platform & Access — this is a
  day-to-day feature for everyone, not an admin-only screen).
- **No real-time/websocket infrastructure exists anywhere in this app** —
  everything, including notifications, is plain request/response (fetched
  on page load). "Messages flowing" in v1 will mean: open a group → fetch
  its message history; new messages show up on next open/refresh, with a
  notification nudging other members. True live/push delivery (polling
  interval or websockets) is a separate, bigger addition — explicitly out
  of scope unless called for later.

### Buildable v1 — locked scope

Resolving the earlier open questions with defaults that keep v1 small and
consistent with how the rest of the app already works:

| Question | v1 decision |
|---|---|
| Who creates groups? | **Admin-only**, via `platform-message-groups.html`. No self-service group creation. |
| Delivery model | **Refresh-based**, confirmed. Open group → fetch history. New post → one `notifications` row per other member (existing bell/list, no new infra). No polling interval, no websockets. |
| Message editing/deleting | **None in v1.** Posts are plain text, append-only, no edit, no delete, no attachments, no @mentions, no threading/replies. A group itself can be retired (`is_active=false`) by an admin, same as a ticket category. |
| Who's in a group | Admin-assigned membership, plus every user is auto-added to the one `is_default=true` group ("All Group") on creation — no one can leave it. |

**Schema** — new migration `db/23_message_groups.sql`:
- `message_groups (id UUID PK, name VARCHAR(100) UNIQUE, is_active BOOLEAN DEFAULT TRUE, is_default BOOLEAN DEFAULT FALSE, created_at)` — seed one row with `is_default = true` ("All Group").
- `message_group_members (group_id UUID FK, user_id UUID FK, PRIMARY KEY (group_id, user_id))`.
- `group_messages (id UUID PK, group_id UUID FK, sender_id UUID FK → users, body TEXT NOT NULL, created_at TIMESTAMPTZ DEFAULT now())`.
- Backfill: insert every existing `users.id` into the default group's membership.
- New `role_permissions` module `messagegroups`, seeded for every role
  (`ADMIN`, `SUPERVISOR`, `USER`, `IT_STAFF`, `GRC_OFFICER`) at `READ+WRITE`
  so everyone can use the feature (not admin-gated the way `platform` is);
  admin-only *actions* (create/retire group, manage membership) are gated
  by `role == 'ADMIN'` inside the servlet, same way `Platform.java` already
  checks within a shared module.

**Backend** — new `MessageGroups.java implements Action` (new file,
following the existing one-class-per-domain pattern seen in
`Notification.java`/`Supervisor.java`), registered in
`InterceptingFilter.SERVICE_MODULE_MAP` as
`SERVICE_MODULE_MAP.put("messagegroups", "messagegroups")`, routed at
`/api/v1/messagegroups`. Actions:
- `list_my_groups` — groups the caller is a member of.
- `list_group_messages` — paged history for one group (membership
  checked server-side, same ownership-check pattern as
  `Supervisor.updateTeamUser`'s `supervisor_id = ?` guard).
- `post_group_message` — insert + fan out `Notification.emitToGroup`.
- Admin-only: `list_all_groups`, `create_group`, `update_group` (rename /
  `is_active`), `add_group_member`, `remove_group_member`.
- `Notification.emitToGroup(groupId, type, title, body, link, excludeUserId)`
  added alongside the existing `emit`/`emitToRole`/`emitToUser`: looks up
  `message_group_members` for the group and loops `emitToUser` per member
  (mirrors the existing `managerChainIds` loop pattern in
  `SelfService.java` ~line 209), skipping the sender.

**Frontend**
- Admin: `web/console/platform-message-groups.html`, new subnav entry on
  `platform.html` (~line 70, alongside `Managers`/`Import Data`) — group
  list + create/rename/retire + member picker (reuse the manager-picker UI
  pattern from `platform-users.html`).
- Everyone: one shared `message-groups.html` page (console and
  selfservice both link to it, consistent with reusing one HTML page
  across roles as already decided for item 5) — left pane lists the
  caller's groups (from `list_my_groups`), right pane is the selected
  group's thread (`list_group_messages` + a post box calling
  `post_group_message`). New root-level nav entry in both shells:
  `web/selfservice/index.html` (~line 71–77, unconditional — no
  role-based `display:none` toggle needed, since every role has access)
  and the console's shared nav bar.

**Explicitly out of scope for v1** (revisit only if asked for): live
push/real-time updates, read receipts, replies/threading, attachments,
@mentions, message edit/delete, self-service group creation, leaving the
default group.

**Implemented 2026-11-28**, matching the locked v1 scope above exactly.

- Migration `db/26_message_groups.sql`: `message_groups`,
  `message_group_members`, `group_messages`; seeded and backfilled the
  default "All Group" for every existing user; seeded `role_permissions`
  for a new `messagegroups` module — `WRITE` for every internal
  human-facing role (`ADMIN` gets `ADMIN`, matching the pattern every
  other module uses), `NONE` for `VENDOR` (excluded: already walled off
  to the vendor-portal service only, same reasoning as item 3's password
  expiry).
- New `MessageGroups.java` (service `messagegroups`, routed via a new
  line in `web/WEB-INF/_processor.tsi` and registered in
  `InterceptingFilter.SERVICE_MODULE_MAP`). Member actions
  (`list_my_groups`, `list_group_messages`, `post_group_message`) check
  `message_group_members` server-side before any read/write — never
  trust the request's `group_id` alone. Admin actions (`list_all_groups`,
  `list_group_members`, `create_group`, `update_group`,
  `add_group_member`, `remove_group_member`) are gated by `role ==
  'ADMIN'` inside the servlet, same pattern as delete-operations
  elsewhere; `update_group`/`add_group_member`/`remove_group_member` all
  additionally block touching the default group (deactivating it, or
  changing its membership) since it's automatic and global.
- `Notification.emitToGroup` added alongside `emit`/`emitToRole`/
  `emitToUser`: loops the group's members (skipping the sender) through
  the existing `emitToUser`, so a new post lands in the same notification
  bell as every other event in the app — confirmed no new infrastructure
  needed.
- `MessageGroups.addToDefaultGroup(conn, userId)`: a new user is added to
  the default group on creation, called from `Platform.provisionUser` and
  `Supervisor.provisionTeamUser` (both already run on a connection the
  call can reuse; neither path can ever produce a `VENDOR` account, so
  the call is unconditional there).
- **Frontend**: one shared `web/message-groups.html` (confirmed: one page
  for every shell, not console-only or selfservice-only) — a group list
  and a thread view with a composer, reused as-is by every role.
  Root-level nav entry added via the existing shared `rbac.js` (console)
  and a new shared `nav.js` addition (self-service) — both scripts
  already run on every page in their shell, so the link is injected once
  rather than hand-edited into the 46 console pages and 8 self-service
  pages that each keep their own copy of the nav markup. Admin screen
  `web/console/platform-message-groups.html` added as a new "Message
  Groups" subnav entry across all 11 `platform-*.html` pages (group
  list, add/rename/retire, and a member picker reusing
  `Platform.listUsers`' search for the "add a user" lookup) plus a
  matching card on `platform.html`.
- **Verified live**: rebuilt and redeployed the dev container; applied
  the migration. Tested the full member-facing path with two disposable
  `USER` test accounts: both landed in "All Group" automatically, one
  posted a message, the other saw it in `list_group_messages` *and*
  received a real notification in the existing bell
  (`GROUP_MESSAGE_POSTED`, correct title/body/link). Confirmed a
  non-admin gets 403 on `list_all_groups`, and posting to a group the
  caller isn't a member of is correctly rejected. **Limitation, stated
  plainly**: the admin-only group CRUD/membership actions
  (`create_group`, `update_group`, `add_group_member`,
  `remove_group_member`) were *not* exercised live — creating even a
  disposable `ADMIN`-role test account was blocked by the session's
  permission classifier as a sensitive action, and that boundary was
  respected rather than routed around. Those paths are verified by code
  review only, following the same structure as the already
  live-tested ticket-category CRUD in item 5 (same COALESCE-update
  pattern, same duplicate-name 409 handling, same ownership/ADMIN-gate
  shape) — low risk, but worth an actual click-through before relying on
  it in production.

---

## 7. Admin-added employees don't show up in the Manager's Team screen; can't reassign a user to a different manager — ✅ FIXES 1–3 DONE, fix 4 open

**Complaint, re-scoped after investigation.** Two symptoms were reported:
(a) employees an admin adds don't show up on the Manager's "My Team"
screen, and (b) the assumption that a manager can only reset
password/deactivate the employees they *personally* added, not ones an
admin added on their behalf.

**Investigated — both trace back to one root cause, not a missing
capability.**

Every manager-side capability — `listMyTeam`, `setTeamUserStatus`
(deactivate/reactivate), `setTeamRecoveryKey` (manager-driven password
reset) — is gated purely by `users.supervisor_id = <calling manager's id>`
(`Supervisor.java` ~lines 191, 306, 350). None of them check who *created*
the account. There is no `created_by`/`provisioned_by` column on `users`
at all (only `helpdesk_tickets`, `change_requests` etc. have `created_by`,
and that tracks who filed a ticket, not who provisioned a user account).
So **(b) is not true as a backend restriction** — a manager can already
reset the password or deactivate any `USER` whose `supervisor_id` points
to them, regardless of whether they or an admin created that account.

The real gap is upstream, in how an admin creates/edits a user on
`web/console/platform-users.html`:
- The "Reports To (Manager)" field (`pu-supervisor-field` /
  `eu-supervisor-field`) has **no `required` attribute** — every other
  field on the Add/Edit User form (name, email, role, password) does.
  Toggled visible only when role = USER (`onProvisionRoleChange`,
  ~line 351), but nothing stops the form from submitting with it left on
  the default blank "Select manager…" option, which sends
  `supervisor_id: ""` → stored as `NULL`.
- `Platform.provisionUser` / `updateUser` accept a blank `supervisor_id`
  silently — there's no server-side check that a `USER` account must have
  one.
- The user list table on the same page (~line 181:
  `Name | Email | Role | Status | Recovery Key`) has **no "Manager"
  column**, so there's no way for an admin to spot, after the fact, which
  employees have no manager assigned — the gap is invisible once made.

So the actual failure mode: an admin adds (or edited) an employee, skipped
or lost the "Reports To" selection, `supervisor_id` ended up `NULL`, and
that employee is now invisible to *every* manager's Team screen and
unmanageable by any of them — which looks exactly like "the employee isn't
showing up" and feeds the mistaken impression that reset/deactivate is
scoped to self-added employees only (it isn't; it's scoped to
`supervisor_id`, which was simply never set).

**Fix.**
1. ✅ **Make "Reports To (Manager)" required for role = USER — DONE.**
   Client-side: `required` now toggled on `pu-supervisor`/`eu-supervisor`
   alongside the existing show/hide in `onProvisionRoleChange`/
   `onEditRoleChange`. Server-side: `Platform.provisionUser` rejects a
   blank `supervisor_id` when `role == 'USER'`; `Platform.updateUser` now
   looks up the user's current role/`supervisor_id` and rejects the update
   if the *resulting* state would be `role == 'USER'` with no
   `supervisor_id` (covers both setting role to USER and clearing
   `supervisor_id` on an existing USER). Trade-off noted: clearing
   `supervisor_id` to `""` on a USER via this endpoint, previously allowed
   for "offboarding," is no longer accepted on its own — offboarding
   should go through role/status instead.
2. ✅ **Add a "Manager" column — DONE.** `platform-users.html`'s user
   table now has a "Reports To" column (via a `LEFT JOIN` to resolve
   `supervisor_name` in `Platform.listUsers`), showing a red "⚠
   Unassigned" flag for any `USER` with no manager. Added a persistent "⚠
   N Unassigned" filter badge (count always computed server-side,
   independent of the current filter, via a new `unassigned_count` in the
   `list_users` response) that toggles a `unassigned_only` filter
   (`role = 'USER' AND supervisor_id IS NULL`) so an admin can find and fix
   any already-orphaned rows — still a manual fix-up per row (no
   `created_by` trail to backfill from automatically), via the same Edit
   User "Reports To" field, which already worked correctly once filled in.
3. ✅ **No change needed** to `setTeamUserStatus`/`setTeamRecoveryKey`
   themselves — confirmed: manager-driven reset/deactivate already covers
   *any* report, not just self-provisioned ones, once `supervisor_id` is
   set correctly by (1)/(2).
4. **Separately** (the originally-reported "can't reassign" gap, still
   real): `Supervisor.java`'s `updateTeamUser` (~line 259–294) only updates
   `username`/`email` — `supervisor_id` is not in its SET list — and
   `web/selfservice/team.html` has no reassignment control. A manager
   still cannot move one of their own reports to a different manager
   themselves; only a platform admin can, via `platform-users.html`'s
   working "Reports To" edit. Add a `reassign_team_user` action in
   `Supervisor.java` (same `id = ? AND supervisor_id = ? AND role = 'USER'`
   ownership check as `updateTeamUser`) plus a control in `team.html`, if
   self-service reassignment (vs. admin-only) is wanted. Needs the same
   scope decision as item 4: reassign to *any* supervisor, or only within
   some defined scope.

---

## Suggested sequencing

1. ✅ **Item 1** (rejected tickets leaking to IT queue) — done.
2. ✅ **Item 2** (approval time in ticket list) — done.
3. ✅ **Item 4** (approval routing to immediate supervisor, Option A) — done.
4. ✅ **Item 3** (configurable password reset) — done.
5. ✅ **Item 7, fixes 1–3** — done. **Item 7, fix 4** (self-service
   reassignment by a manager, vs. admin-only today) is a separate,
   optional follow-up needing the same scope decision as item 4.
6. ✅ **Item 5** (route tickets to other teams, role-based) — done.
7. ✅ **Item 6** (Message Groups, user-defined bundles) — done. Admin-only
   group CRUD/membership verified by code review only (see item 6's own
   note) — worth a manual click-through before relying on it.
