# TSI Compass

**The beginner's open source IT GRC and ITSM platform.**

TSI Compass is a beginner-friendly, self-hosted IT GRC platform built right on top of the daily IT work you already do. It connects your compliance needs (policies, risk registers, controls, audits, incidents, and reports) directly to your helpdesk tickets, change requests, and asset inventory. Everything sits behind a clean web console with a tamper-proof log for every action.

---

## Features

### For IT & Information Security Teams

The console, used by `ADMIN`, `GRC_OFFICER`, and `IT_STAFF`.

| Module | What it covers |
|--------|---------------|
| **Platform & Access** | Organisation structure, departments, user provisioning, role-based access control with admin-definable custom roles, API key management, and a full platform audit trail |
| **Governance & Policy** | Policy library, governance committees, and attestation workflows |
| **Risk & Vulnerability** | Risk register, VAPT tracking, risk scoring, and treatment plans, plus **Third-Party Risk**: rate your vendors by risk, assess them with a questionnaire, track their findings, contracts and certificates, and optionally let them answer online |
| **Compliance & Controls** | Controls register, framework mappings (ISO 27001, SOC 2, etc.), and exception management |
| **Audit & Evidence** | Audit scheduling, findings, and an evidence locker |
| **IT Operations** | Asset inventory, change management, a lightweight vendor register (risk tiers and reviews live in Third-Party Risk and are visible only to GRC), help desk with tickets routed by category to IT staff or any other role you create, plus a Software Inventory (SBOM) and Crypto Inventory (CBOM) of the components and cryptographic assets that make up your software estate, optionally linked to IT assets, with bulk import |
| **Data Governance** | Data Principal registry (who your data is about, e.g. Customer, Employee, Patient), a self-declared data asset inventory (what data exists, where, purpose, retention, recipients, and access) tagged by principal, a compliance gap check per asset against mapped framework requirements, data flow mapping (including unapproved/shadow-IT channels like personal WhatsApp or email), a RoPA (Record of Processing Activities) export filterable by framework or by data principal, DPIAs (Data Protection Impact Assessments) auto-derived from the register and flows with a Draft → Under Review → Approved → Submitted workflow, and Data Discovery, which matches column names in an uploaded database schema export against India-focused rules (Aadhaar, PAN, GSTIN, UPI and more) and proposes Data Register entries for you to accept or reject |
| **Incidents** | Incident register, knowledge base, and staff training records |
| **Reports** | Exportable compliance and risk summary reports |

### For End Users

A separate Self-Service Portal, used by `USER` (Employee) and `SUPERVISOR` (Manager) - no console access.

| Role | What they can do |
|------|-------------------|
| **Employee** | Submit helpdesk tickets and change requests, track their status, and complete policy attestations and training |
| **Manager** | Everything an Employee can do, plus provision and manage their own team and approve or reject their direct reports' tickets and change requests - optionally required, deployment-wide, before IT/GRC ever sees them. Managers can themselves be organized into up to 5 levels (Manager-1 through Manager-5) reporting up a chain; a Manager can also see (but not necessarily approve) every request from their whole downline on Team Requests |

### For Vendors

An optional Vendor Portal at `/vendorportal/` (off unless `TSI_VENDOR_PORTAL_ENABLED=true`). Vendors sign in, answer the questionnaire sent to them, attach evidence and submit. They see nothing else in Compass.

### For Everyone

**Message Groups** - available to every signed-in user, console or self-service. An Admin creates named groups (Platform & Access > Message Group Config) and assigns members; everyone is also auto-enrolled in a default "All Group" that can't be left. Each group has a simple message thread with file attachments, and a new post notifies every other member through the existing notification bell.

**Authentication and access control**

- Session-based JWT login with per-module RBAC. Roles are data-driven (Platform & Access > Roles and Permissions): the six built-in roles (`ADMIN`, `GRC_OFFICER`, `IT_STAFF`, `SUPERVISOR` i.e. Manager, `USER` i.e. Employee, `VENDOR` for the optional vendor portal) plus any custom role an Admin creates, each with its own module permission matrix. A role with read-only access to a module cannot call its write functions, and the pages of a module a role cannot use are not served to it
- Failed sign-ins are rate-limited per account and address
- Optional deployment-wide **Manager approval** setting (Platform & Access > Business Settings): when enabled, an Employee's tickets and change requests are held for their immediate Manager to approve or reject before IT/GRC staff can see them, escalating automatically to the next Manager up after a configurable number of days (default 2) if it's still pending
- Optional **password expiry** (Platform & Access > Business Settings): force a password change every 30, 60 or 90 days; an expired account is routed to a dedicated change-password screen and can't do anything else until it changes its password
- Machine-to-machine access via API key + secret pairs (key and secret hashed at rest; plain values shown once at creation)
- Per-user 5-word recovery passphrase for self-service password recovery
- Every action written to an immutable `system_audit_trail` table


---

## Video Demos

| Demo | Link |
|------|------|
| **Installation Walkthrough** | [https://youtu.be/WRR5JjrhSmY](https://youtu.be/WRR5JjrhSmY) |
| **Functional Overview** | [https://youtu.be/bVPx1KHzx0w](https://youtu.be/bVPx1KHzx0w) |
| **Ticketing System Demo - Supervisor Approval** | [https://youtu.be/SBxnE55q3Z8](https://youtu.be/SBxnE55q3Z8) |
| **Data Governance Module** | [https://youtu.be/o_s8M9JCoq8](https://youtu.be/o_s8M9JCoq8) |
| **Third Party Risk Management Module** | [https://youtu.be/ZT7UIo7GBqg](https://youtu.be/ZT7UIo7GBqg) |
---

## Quick start

**Prerequisites:** Docker and Docker Compose.

```bash
git clone https://github.com/tsi-coop/tsi-compass.git
cd tsi-compass

# Create a one-time setup token. Compass will not let anyone create the first admin without it.
echo "TSI_BOOTSTRAP_TOKEN=$(openssl rand -hex 32)" > .env
cat .env        # keep this value, you will paste it into the setup page

docker compose up -d
```

Then create the first admin:

1. Open **http://localhost:8085/setup/**.
2. Paste the `TSI_BOOTSTRAP_TOKEN` value from `.env`, enter the admin name, email and a password of at least 10 characters, and submit.
3. Sign in at **http://localhost:8085/**.

If `TSI_BOOTSTRAP_TOKEN` is not set, setup is disabled and the page returns an error (503). Once the admin exists, setup cannot be run again; you can remove the token from `.env` and restart.

Next, head to **http://localhost:8085/tour** for a guided introduction to the platform. It walks you through each module and is the best starting point before exploring the console.

### Environment variables

All secrets have safe local defaults, except `TSI_BOOTSTRAP_TOKEN`, which has none. Override them for any non-local deployment.

| Variable | Default | Description |
|----------|---------|-------------|
| `POSTGRES_DB` | `tsi_compass` | Database name |
| `POSTGRES_USER` | `tsi_admin` | Database user |
| `POSTGRES_PASSWD` | `secure_dev_password` | Database password |
| `JWT_SECRET` | *(dev placeholder)* | Secret used to sign JWTs (**change in production**) |
| `DB_ENCRYPTION_KEY` | *(dev placeholder)* | Key for field-level encryption (**change in production**) |
| `TSI_LOOKUP_SALT` | *(dev placeholder)* | Salt for deterministic lookups (**change in production**) |
| `TSI_BOOTSTRAP_TOKEN` | *(none - required)* | Token required to create the first admin at `/setup/`. If unset, setup is disabled (503). Generate with `openssl rand -hex 32`, set it before first boot, then unset or rotate it after setup |
| `APP_PORT_MAP` | `8085:8080` | Host:container port mapping |
| `DB_PORT_MAP` | `5437:5432` | PostgreSQL port mapping |
| `TSI_EXPORT_PATH` | `/var/lib/tsi-compass/exports/` | Report export directory |
| `ALLOWED_ORIGINS` | `http://localhost:8085` | CORS allowed origin |
| `TSI_VENDOR_PORTAL_ENABLED` | `false` | Turns on the vendor portal (`/vendorportal/`). When off, vendor logins are refused and the portal pages return 404. If you turn it on, only `/vendorportal/`, `/index.html` and `/api/` need to be reachable from outside; the console can stay on your internal network |

## Documentation

| Document | What it covers |
|---|---|
| [Features](docs/specs/features.md) ([PDF](docs/specs/features.pdf)) | Every module, its processes and its stakeholders, at a glance |
| [System Design](docs/architecture/system-design.md) | Architecture, request flow, roles and permissions, module map, Data Governance, Third-Party Risk and Vendor Portal design, security model, configuration, known limits |

### Guides

| If you are... | Read | It covers |
|---|---|---|
| A developer building from source | [Local Development Guide](docs/guides/local-development-guide.md) | Prerequisites, Docker and WAR builds, database scripts, adding a module |
| Taking it to production | [Production Deployment Guide](docs/guides/production-deployment-guide.md) | Secrets, TLS, network, hardening, backups, upgrades |
| An Admin | [Platform and Access Guide](docs/guides/platform-and-access-guide.md) | Users, roles and permissions, API keys, business settings, import, audit trail |
| In GRC | [Governance and Policy](docs/guides/governance-and-policy-guide.md), [Risk and Vulnerability](docs/guides/risk-and-vulnerability-guide.md), [Compliance and Controls](docs/guides/compliance-and-controls-guide.md), [Audit and Evidence](docs/guides/audit-and-evidence-guide.md) | The day-to-day GRC modules |
| Managing vendors | [Third-Party Risk Guide](docs/guides/third-party-risk-guide.md), [Vendor Portal Guide](docs/guides/vendor-portal-guide.md) | Tiering, assessments, findings, contracts, and how to test the vendor portal end to end |
| Working on DPDP | [Data Governance Guide](docs/guides/data-governance-guide.md) | Principals, Register, Flows, RoPA, DPIA, Discovery; demo data in [`examples/datagov`](examples/datagov/) |
| In IT or security operations | [IT Operations Guide](docs/guides/it-operations-guide.md), [Incidents and Awareness Guide](docs/guides/incidents-and-awareness-guide.md) | Changes, assets, helpdesk, SBOM and CBOM, incidents, training |
| Reporting | [Reports and Dashboard Guide](docs/guides/reports-and-dashboard-guide.md) | Dashboard, CSV exports, monthly report |
| An employee or manager | [Self-Service Portal Guide](docs/guides/self-service-portal-guide.md) | Tickets, change requests, approvals, team management |

Every module's API functions are listed at `/tour/api.html` in a running instance.

---

## Backups

Configurable scripts for daily database backups (to a NAS mount or any other destination directory) and restore/verification are provided in [`scripts/`](scripts/README.md) - see that README for setup, scheduling, and restore instructions.

---

## Project structure

```
tsi-compass/
├── db/
│   ├── 01_init.sql                # Full schema (tables, triggers, seed data)
│   ├── 02_data_register.sql      # Data Register module schema (applied after 01_init.sql)
│   ├── 03_selfservice.sql        # Self-service portal schema additions
│   ├── 04_notifications.sql      # In-app notifications schema
│   ├── 05_ticket_escalation.sql  # Unique index enforcing one incident per escalated ticket
│   ├── ...                       # 06-17: ticket categories, asset categories, manager hierarchy, attachments, etc.
    ├── 18_data_governance.sql    # Data Governance module: principals, purpose/retention/access, gap mappings, data flows
│   ├── 19_dpia.sql               # DPIA under Data Governance: dpias table, is_large_scale / involves_profiling on data_assets
│   ├── 20_data_discovery.sql     # Data Discovery: sources, imports, findings and seeded column-name detection rules
│   ├── 21_tprm.sql               # Third-Party Risk: vendor risk columns, questionnaires, assessments, findings, contracts, documents
│   ├── 22_vendor_portal.sql      # Vendor portal: VENDOR role, request state on assessments, vendor evidence
│   ├── 23_approval_escalation.sql # business_settings key for the approval-escalation day threshold
│   ├── 24_password_expiry.sql    # users.password_changed_at + business_settings password_expiry_days
│   ├── 25_ticket_team_routing.sql # Superseded by 27_dynamic_roles.sql below; kept for migration history
│   ├── 26_message_groups.sql     # Message Groups: groups, membership, messages, default "All Group"
│   ├── 27_dynamic_roles.sql      # roles table; users.role and ticket_categories.owning_role become FKs into it
│   └── 28_message_group_attachments.sql # File attachments on Message Group posts
├── docs/
│   ├── architecture/             # system-design.md, the one consolidated design document
│   └── guides/                   # Task-oriented guides, one per module
├── examples/
│   ├── datagov/                  # Data Governance demo data (Varam DPDP RoPA scenario, discovery CSVs) - see its README
│   └── policy/                   # Sample IT policy PDF
├── scripts/
│   ├── backup.sh                 # Daily DB backup to a shared/NAS directory (see scripts/README.md)
│   └── restore.sh                # Restore + verify a backup (see scripts/README.md)
├── src/
│   └── org/tsicoop/compass/
│       ├── framework/            # Servlet filter, routing, JWT, DB pool, helpers
│       └── service/v1/           # One class per API module (Platform, Risk, Controls...)
├── web/
│   ├── index.html                # Login page
│   ├── password-reset.html       # Self-service password recovery
│   ├── setup/                    # First-time setup wizard
│   ├── tour/                     # Onboarding guide and API reference
│   ├── console/                  # Authenticated GRC console (all module pages + rbac.js)
│   └── WEB-INF/
│       └── _processor.tsi        # URL to Java class routing table
├── Dockerfile
├── docker-compose.yml
└── pom.xml
```

---

## API

All API calls are `POST /api/v1/{module}` with `Content-Type: application/json`.

**Authentication** (machine/integration use):
```
X-API-Key: <key>
X-API-Secret: <secret>
```

Every request body includes a `_func` field that selects the operation:
```json
{ "_func": "list_risks", "status": "OPEN" }
```

See **`/tour/api.html`** in the running app for a full reference of every module and function.

---

## Password recovery

If a user forgets their password:

1. **Admin resets it directly** - Platform & Access > User Management > Reset Password
2. **Self-service** - if the admin has set a recovery passphrase for the user (User Management > "Set Key"), the user can recover their own access at `/password-reset.html` by entering their email and 5-word passphrase

---

## Changelog

### v0.5

- **Dynamic Roles** - roles are no longer a hardcoded list. Platform & Access > Roles and Permissions gained an **Add Role** action: a new role starts with Helpdesk and Message Groups access only, and an Admin fills in the rest with the existing Edit Permissions matrix. Helpdesk ticket categories now route to any role this way (`owning_role`), not just a fixed team list.
- **Helpdesk: rejected tickets/changes are now unmistakable, not invisible** - fixed a bug where a rejected ticket or change request looked identical to an approved one once it reached the IT/GRC queue, leaving staff unable to tell it had been rejected. It now shows a clear red "Rejected" pill (with the rejection reason as a tooltip) everywhere it appears - IT/GRC queues, Team Requests, and My Requests - instead of either blending in or disappearing.
- **Approval timestamp shown** - ticket and change-request lists and detail panels (My Requests, Team Requests, Approvals, and the IT/GRC console queues) now show when an item was approved or rejected, not just the outcome.
- **Approved By, and the ticket description, were missing from reports** - the Helpdesk Tickets export left out the ticket description entirely, and neither the Helpdesk Tickets nor Change Management export/report said who had approved or rejected an item, only when. Both exports now include the approver's name alongside the existing approval timestamp, and the Helpdesk Tickets export includes the description; the console and self-service detail views (ticket/change modals, My Requests, Team Requests) now show "Approved By"/"Rejected By" next to the timestamp as well.
- **Fixed stale screens after a release** - static pages, scripts and styles were served with no `Cache-Control` header, so browsers could keep showing a page from a previous release out of disk cache for a while after a new version was deployed. Every static response now sends `Cache-Control: no-cache, must-revalidate`, so the browser revalidates with the server (a cheap `304` if nothing changed) instead of silently reusing a stale copy.
- **Approval routing narrowed to the immediate Supervisor** - previously any Manager in a reporting chain could approve or be notified about a pending ticket or change request, which was noisy for deep chains. Approval is now scoped to the direct Supervisor only, with automatic escalation to the next Manager up after a configurable number of days if it's still pending (Business Settings > Approval Escalation, default 2 days). Team Requests visibility (a Manager's whole downline) is unchanged.
- **Configurable password expiry** - a new Business Settings > Password Expiry control (Off/30/60/90 days) forces a password change on login once a password is that old, via a new self-service Change Password screen. Off by default; not applied to vendor accounts, which have their own admin-driven reset path.
- **"Reports To" is now required for Employees** - provisioning or editing a user as `USER` now requires a Manager, closing a gap where an employee with no manager assigned was invisible to every Manager's Team screen. Platform & Access > Users gained a "Reports To" column and an "⚠ Unassigned" filter to find and fix any already-orphaned accounts.
- **Message Groups** - a new WhatsApp-style feature for everyone, console and self-service. Admins define named groups and assign members (Platform & Access > Message Group Config); every user is also auto-enrolled in a default "All Group" that can't be left. A new root-level "Message Groups" page lets any signed-in user read and post in their groups, with file attachments, and a new post notifies the other members through the existing notification bell.

### v0.4.4

- **Security: mitigated CVE-2026-114938 ("Java4Shell")** - a heap out-of-bounds write in OpenJDK's AVX-512-accelerated Base64 decoder intrinsic. The Docker base image (`jetty:11-jdk17`) resolves to Temurin 17.0.17, within the publicly reported affected range (17.0.6-17.0.21). `Dockerfile` now sets `JAVA_TOOL_OPTIONS="-XX:-UseBASE64Intrinsics"`, forcing the plain-Java Base64 fallback regardless of host CPU. This is a runtime mitigation pending an upstream JDK patch, not a code change in this application; see [docs/security-fixes/1.md](docs/security-fixes/1.md). Binary (non-Docker) installs should add `JAVA_TOOL_OPTIONS=-XX:-UseBASE64Intrinsics` to their environment/`.env` and restart.
- **Varam demo reset script** - `examples/datagov/reset-varam-data.sql` removes the Varam demo data (assets, flows, DPIAs, discovery sources and findings) so either demo path can be loaded again. Other Data Register rows and the seeded vendors are left alone.
- **TPRM: send-to-portal prompt** - an open assessment that has not been sent to the vendor now shows a "Not yet sent to the vendor" banner with a **Send to vendor portal** button, so the vendor can answer online, or you can fill it in yourself below.
- **Login page** - removed the stale `v0.32` version label.

### v0.4.3

- **Data Governance module** - a new top-level console section replacing the old standalone Data Register page, built around four pieces:
  - **Data Principals** - an org-editable register of who your data is about (Customer, Employee, Patient, Vendor Contact, Prospect by default, and freely extendable), tagged onto data assets many-to-many.
  - **Purpose, retention, recipients, access** - the Data Register's Add/Edit modal now captures purpose, processing basis, retention period, deletion trigger, and controller/processor role, plus who a data asset is shared with and who has access to it.
  - **Gap assessment** - every data asset is checked live against four conditions (reviewed, processing basis recorded, retention recorded, mapped to a compliance requirement), surfaced as a Gaps stat card, a "Has gaps" filter, and a pass/fail checklist on each asset.
  - **Data Flow Mapping** - a new page recording how data actually moves between systems and parties, including free-text endpoints for channels nobody formally manages (a personal WhatsApp, a personal email account), with an Unapproved-channel badge and cross-border transfer tracking.
  - **RoPA Export** - a Record of Processing Activities export, in standard DPDP/GDPR Art. 30 shape, filterable by framework or by data principal - the filtered view is meant as the working input for drafting a consent policy for that principal.
- **Data Governance: DPIA and Data Discovery** - DPIAs auto-derived from the register and flows with an approval workflow; Data Discovery matches column names in an uploaded schema export against India-focused rules and proposes Data Register entries for review.
- **Software Inventory & Crypto Inventory moved under IT Operations** - the former Supply Chain module (SBOM/CBOM) is now reachable from IT Operations, relabeled Software Inventory and Crypto Inventory; the standalone Supply Chain menu is retired.
- **Third-Party Risk Management** - a new page under Risk & Vulnerability to manage vendor risk:
  - Rates each vendor Low to Critical, based on what they do and what data they receive.
  - Assesses vendors with a ready-made questionnaire and scores the result.
  - Tracks findings, contracts and certificates, and flags gaps such as personal data shared with no DPA.
  - Optional **vendor portal** (off by default): vendors answer the questionnaire online and see nothing else.
  - Deleting a vendor now archives it instead of erasing its history.
- **Documentation reorganised** - the planning documents are replaced by one [System Design](docs/architecture/system-design.md), and a [guide](docs/guides/) for each module. The Varam demo gains discovery CSVs and a script to finish the scenario after Discovery.
- **Sign-in throttling** - repeated failed sign-ins for the same account from the same address are now rate-limited (429) for every role.
- **Access control** - roles with READ on a module can no longer call write functions, and the console pages of a module a role has no access to are no longer served.

### v0.4.2

- **Multi-level Manager hierarchy** - Managers can now be organized into up to 5 levels (Manager-1 through Manager-5) on a new Platform > Managers screen, each reporting to the manager one level above them. Ticket and change-request approvals flow up this same chain, rather than stopping at a single Manager.
- **Ticket & change request attachments** - Employees can attach files to a helpdesk ticket or change request at submission, and IT/GRC staff can view them from the console; every upload is checksum-verified (SHA-256).
- **Ticket time shown, not just date** - created/submitted timestamps for tickets and change requests, across the console and self-service portal, now show the actual time (in the viewer's local timezone) instead of a date-only value.
- **Date-based ticket filters** - the Helpdesk console can now filter tickets by a Created date range and a Closed date range, in addition to status, priority, and category.
- **Richer ticket exports** - the Helpdesk Excel/CSV export now includes Subcategory, Closed Date, and Resolution Notes columns. A ticket's closed date is recorded automatically when it moves to CLOSED, and cleared if it's reopened.

### v0.4.1

- **Manager-issued password reset keys** - Managers can now reset a team member's password from the My Team page by generating a one-time 5-word recovery passphrase, the same mechanism Admins use, instead of setting a plaintext password directly.
- **Consistent "Password Reset Key" labeling** - the Admin and Manager screens now use the same "Password Reset Key" wording for this action.

### v0.4

- **Manager approval workflow** - a new optional deployment-wide setting (Platform & Access > Business Settings) routes an Employee's helpdesk tickets and change requests to their assigned Manager for approval or rejection before IT/GRC staff can see them. Employees with no assigned Manager are blocked from submitting until one is assigned.
- **Manager Portal: My Team** - Managers can provision, edit, suspend/reactivate, and reset the password for the Employees who report to them, directly from the self-service portal, without needing Admin access.
- **Manager Portal: Approvals** - a dedicated queue where Managers review and approve or reject pending tickets and change requests from their team.
- **Employee / Manager role labels** - the `USER` and `SUPERVISOR` roles now display as "Employee" and "Manager" throughout the console and self-service portal for clarity (underlying role keys are unchanged).
- **Supply Chain module (SBOM/CBOM)** - new Supply Chain console page for tracking a Software Bill of Materials and Cryptography Bill of Materials, each entry optionally linked to an IT asset, with add/edit/delete and bulk import.

### v0.3

- **Search + pagination across the console** - added server-side search and pagination to every list view
- **Self-service portal** - created a self service portal for employees to manage the ITSM activities.
- **One-click ticket-to-incident escalation** - Helpdesk tickets can now be escalated to a Security Incident directly from the ticket
- **White labeling** - Branding support

### v0.2

- **Data Register module** - new self-declared data discovery and classification register (`data_assets` table), tracking what data exists, where it lives, its category and sensitivity, and a `DISCOVERED` → `CLASSIFIED` → `REVIEWED` review workflow. Entries can optionally link to an existing IT asset or vendor instead of re-entering ownership details.
- Added a **Data Register** console page and nav entry (positioned after IT Operations, since records commonly link to assets/vendors managed there).
- New `data` module added to the RBAC permission matrix (`ADMIN`: full access, `GRC_OFFICER`: read/write, `IT_STAFF`: no access).
- Schema split: `db/init.sql` renamed to `db/01_init.sql`; Data Register tables and seed permissions now live in their own `db/02_data_register.sql`, applied after the base schema.

---

## License & Contributions

This project is fully open-source and distributed under the Apache 2.0 License. You are completely free to fork, modify, and customize the codebase to fit your specific technical or enterprise needs without any restriction.

**Contributing Back to the Main Project**

If you have built an optimization, bug fix, or feature extension that you believe would add value to the core platform, we would love to review it. To ensure the main repository remains highly stable and securely managed, direct commits to the main branch are restricted.

If you wish to give back your changes to the project, please follow this process:

**Email the Repository Owner:** Send a brief summary of your modifications and a link to your code branch directly to admin@tsicoop.org.

Every contribution is manually evaluated for architectural alignment, readability, and long-term maintenance impact before integration. Thank you for respecting this workflow and helping us maintain a clean, resilient core!

