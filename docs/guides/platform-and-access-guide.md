# Platform and Access Guide

For Admins. Platform and Access manages who can sign in, what each role can do, and the audit trail. Only `ADMIN` can use this menu by default.

## Users
**Users** lists console users - the six built-in roles (`ADMIN`, `GRC_OFFICER`, `IT_STAFF`, plus the self-service and vendor-portal roles below) and any custom role you've added. You can provision a user, edit, suspend or reactivate, and reset a password. A recovery passphrase (five words) can be set for each user so they can reset their own password at `/password-reset.html`. Provisioning or editing a user as `USER` (Employee) requires a "Reports To" manager - a user table column and an "⚠ Unassigned" filter badge help you find and fix any existing employee missing one. Self-service users (Employees and Managers) are provisioned by Admins or by their Managers; vendor portal users are created from Third-Party Risk only.

## Roles and Permissions
**Roles and Permissions** edits the matrix of role against module with a level of `NONE`, `READ`, `WRITE` or `ADMIN`.
- `READ` can call read-only functions (get, list, search, export, download, count, check).
- `WRITE` can also create and change records.
- `ADMIN` can also delete.

Roles themselves are not fixed. **Add Role** creates a custom role (e.g. "Facilities Staff") starting with `WRITE` on Helpdesk and Message Groups only; use **Edit Permissions** afterwards to grant it access to any other module, the same way you would for a built-in role. A custom role can also own a Helpdesk ticket category, so its tickets route to that role's queue instead of IT's.

Changes take effect within five minutes (permissions are cached). Menus and pages hide or refuse what a role cannot use, and the server enforces the same rules on every API call.

## Managers
**Managers** registers the Manager-1 to Manager-5 reporting chain for the self-service portal. Approval of a pending ticket or change request is scoped to the requester's immediate Manager only, escalating automatically to the next Manager up after a configurable number of days if it's still pending (see Business Settings below) - this is narrower than *visibility*: a Manager can still see every request from their whole downline on Team Requests, just not necessarily approve it. See the [Self-Service Portal Guide](self-service-portal-guide.md).

## Business Settings
Deployment-wide switches:
- **Require Manager Approval** - when on, an Employee's tickets and change requests are held for their Manager before IT and GRC staff can see them.
- **Approval Escalation** - how many days a pending approval waits with the immediate Manager before the next Manager up can also see and act on it (default 2).
- **Password Expiry** - Off, or force a password change every 30, 60 or 90 days. An expired account is routed to a dedicated change-password screen on next login and can't do anything else until it changes its password. Does not apply to vendor accounts.

## Categories
**Ticket Categories** (and subcategories) and **Asset Categories** are the lists staff choose from. A ticket category's **owning role** decides whose Helpdesk queue its tickets land in (any role, built-in or custom - not just IT). Retire a category instead of deleting it; existing records keep their label.

## Message Group Config
Define named Message Groups (e.g. "TN Group", "Coimbatore Group") and assign specific users as members - separate from roles and from Helpdesk's role-based ticket routing above. Every user is automatically a member of the default "All Group", which can't be edited or left. Rename or retire a group here; the group's own message thread is the shared **Message Groups** page every signed-in user has.

## API Keys
Create key and secret pairs for integrations. The secret is shown once and only its hash is kept. Call the API with `X-API-Key` and `X-API-Secret` headers; calls are checked against the same module permissions.

## Import Data
Download a spreadsheet template, fill it in and bulk-import helpdesk tickets, change requests, IT assets, vendors, Data Register entries, audit observations, and CBOM and SBOM components. Risks, vulnerabilities and framework controls have bulk-add or import actions on their own pages.

## Break Glass Key
An emergency credential for recovering an Admin account when normal recovery is unavailable. Store it offline and use it only in an emergency.

## System Audit Trail
An append-only, hash-chained record of every action (who, what, when, with context). Records cannot be edited or deleted, and each carries the hash of the one before it, so tampering is detectable. Search by action text and filter by date range to find an entry.
