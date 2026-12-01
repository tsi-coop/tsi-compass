# TSI Compass: Functional Specification

TSI Compass is a self-hosted IT GRC and ITSM platform. It connects everyday IT work (helpdesk tickets,
change requests, asset inventory) to the compliance program built on top of it: policies, risk, controls,
audits, incidents and data governance, with one shared user base, permission model and audit trail across
every module.

## Platform & Access

**Stakeholders:** Admin

- Provision, edit, suspend/reactivate and reset the password of any user
- Define roles: six built-in roles (Admin, GRC Officer, IT Staff, Supervisor/Manager, User/Employee,
  Vendor) plus any number of custom roles created from this screen
- Set a None/Read/Write/Admin permission level per role, per module, in a single matrix; a new custom
  role starts scoped to Helpdesk and Message Groups only until granted more
- Register the Manager-1 through Manager-5 reporting hierarchy used by the self-service portal
- Configure business-wide settings: require Manager approval on tickets/changes, the approval escalation
  window in days, and password expiry (off, or every 30/60/90 days)
- Maintain the Helpdesk ticket categories and subcategories, each with an owning role that decides whose
  queue its tickets land in, and the Asset categories used by IT Operations
- Configure Message Groups: create, rename and retire named groups of users, and manage who belongs to
  each one
- Download a spreadsheet template and bulk-import helpdesk tickets, change requests, IT assets, vendors,
  Data Register entries, audit observations, and CBOM/SBOM components
- Issue API key and secret pairs for machine-to-machine integrations, scoped by the same permission levels
- Hold the break-glass key, an emergency credential for recovering an Admin account
- Search and filter the system audit trail, an append-only, hash-chained record of every action taken in
  the system

## Governance & Policy

**Stakeholders:** GRC Officer (write), Admin, Employees and Managers (acknowledge only)

- Maintain a calendar of governance committee meetings with date, venue and agenda
- Mark each meeting Scheduled, Tentative, Conducted or Cancelled; log minutes; track action items with an
  owner and status
- Maintain a register of policies, standards, guidelines and SOPs with type, version, framework tags and
  review date, optionally arranged under a parent policy
- Move each document through Draft, Under review, Approved, Published, Archived; approval records who
  approved it
- Publish a policy to make it visible to every employee in the self-service portal
- Record each employee's acknowledgement against the policy they attested to

## Risk & Vulnerability

**Stakeholders:** GRC Officer, Admin

- Add a risk with title, description, category, impact (1 to 5) and likelihood (1 to 5); the inherent
  score (impact times likelihood) is calculated automatically
- Choose a treatment (Accept, Mitigate, Transfer, Avoid), list mitigating controls, and record residual
  impact and likelihood once treatment is in place
- Track each risk through Identified, Assessed, Treated, Monitored, Retired, with an assigned owner
- View the register as a heatmap plotted by impact and likelihood
- Log VAPT engagements (penetration tests, scans) and the vulnerabilities they find, each with a severity
  (Critical to Low) and an SLA deadline
- Track vulnerability status through Open, Assigned, In progress, Resolved, False positive, and link a
  recurring vulnerability to the matching risk
- Bulk-import risks and vulnerabilities, for example from a scanner report

## Third-Party Risk

**Stakeholders:** GRC Officer, Admin; Vendors (via the Vendor Portal)

- Add a vendor and profile it: type, business criticality, business owner, and whether it processes
  personal data, stores data outside India, has network access, or depends on a fourth party
- Compute an inherent risk tier (Low, Medium, High, Critical) from that profile and linked data; the tier
  sets the required review frequency (6, 12, 24 or 36 months)
- Start an assessment against a chosen questionnaire; answer it directly or send it to the vendor portal
  for the vendor to complete online
- Complete an assessment to compute a score, set residual risk, and record a conclusion (Approved,
  Approved with conditions, Rejected); a completed assessment is read-only and reassessment creates a new
  record
- Track findings with an owner, severity, due date and status (Open, In progress, Remediated, Closed);
  accept a finding only with a reason, or escalate it to the Risk Register
- Record contracts (MSA, SOW, DPA, NDA, SLA) with dates, notice period and clause checks (security, breach
  notification, audit right, data return or deletion), and upload certificates with a validity date
- Move a vendor through Prospect, Onboarding, Active, Offboarding, Terminated; deleting a vendor archives
  it rather than erasing its history
- Review an automatically computed list of gaps: personal data with no DPA, overdue or missing review,
  expiring evidence, overdue high findings, and ended vendors still receiving data
- Manage questionnaire templates; a template that has been used is locked and must be cloned to change

## Compliance & Controls

**Stakeholders:** GRC Officer, Admin

- Maintain frameworks and their requirements; ISO 27001, DPDP and SOC 2 ship seeded, and more can be
  imported
- Maintain a controls register mapped to one or more requirements, each with an owner and an
  implementation status
- Collect control attestations from owners (Pending, Compliant, Non-compliant, Approved); framework
  readiness percentages are derived from this
- Record how often each control should be re-attested (daily through annually, or continuous)
- Raise a policy or control exception with a reason, compensating controls and a mandatory expiry date;
  approve or reject it, and let it expire automatically once its date passes

## Audit & Evidence

**Stakeholders:** GRC Officer, Admin

- Schedule audits and track each through Planned, In progress, Remediation, Closed
- Log findings and observations against an audit with a priority (High, Medium, Low), linked to the risk
  or control they relate to
- Track remediation for each observation: action plan, owner, target date
- Bulk-import observations from a spreadsheet
- Upload evidence to the evidence locker; each file is stored with a SHA-256 checksum and locked on
  upload so later tampering is detectable
- Attach evidence to an observation and download it again at any time

## IT Operations

**Stakeholders:** IT Staff (write), GRC Officer (read), Employees and Managers (submit via self-service)

- Register IT assets with category, criticality, patch status, tag, location and lifecycle state
- Move a change request through BRD, Solution design, Approval, QA testing, UAT, Production deployment;
  each stage can require a specific document before it advances, attach files and discuss in a comment
  thread
- Log helpdesk tickets with category, subcategory, status (Open, In progress, Resolved, Closed),
  resolution notes and attachments
- Route a ticket by its category's owning role: a role sees only its own category's tickets, except Admin
  and GRC Officer, who see every category
- Escalate a ticket to a Security Incident in one click (one incident per ticket)
- Maintain a lightweight vendor register (agreement details, licence expiry); risk tiers and assessments
  live in Third-Party Risk instead
- Maintain a Software Inventory (SBOM): components with version, supplier and licence, optionally linked
  to an asset
- Maintain a Crypto Inventory (CBOM): algorithms, certificates, keys and protocols, with key size and
  certificate expiry, optionally linked to an asset
- Bulk-import assets, SBOM and CBOM entries

## Data Governance

**Stakeholders:** GRC Officer, Admin

- Maintain the Data Principal registry: who your data is about (Customer, Employee, Patient, and any
  category you add)
- Maintain the Data Register: system type, location, volume, owner, category, sensitivity, purpose,
  processing basis, retention period, deletion trigger, controller/processor role, recipients and access,
  for each data asset
- Run a gap check that flags any entry missing a review, a processing basis, a retention or deletion
  trigger, or a mapped framework requirement
- Map data flows between systems and parties, including free-text endpoints for channels nobody manages
  (a personal WhatsApp or email account), flagging unapproved channels and cross-border transfers
- Export a Record of Processing Activities (RoPA), filterable by framework or by data principal
- Auto-generate a DPIA per register entry, scored from sensitivity, profiling, financial data, cross-border
  transfer, third-party sharing and scale; move it through Draft, Under review, Approved, Submitted, and
  flag it stale if the underlying register or flows change afterward
- Run Data Discovery: upload a database schema export (column names and types only, never data), match
  column names against India-focused detection rules, and accept or reject the proposed Data Register
  entries

## Incidents & Awareness

**Stakeholders:** IT Staff, GRC Officer

- Log an incident with title, description and severity (Critical, High, Medium, Low); track it through
  New, Investigating, Contained, Resolved, Closed
- Record a root-cause analysis: timeline, business impact, root cause and preventative actions; generate
  an RCA report from it
- Attach documents to an incident
- Maintain a security knowledge base of runbooks, best practices and lessons learned
- Create training campaigns, attach material, and enrol staff; employees complete assigned training from
  the self-service portal, and completions are recorded

## Reports & Dashboard

**Stakeholders:** All roles, scoped to what each can access

- View the executive dashboard on sign-in: control readiness, open risks, policy tasks, evidence
  artifacts, vendor reviews overdue, and a recent activity feed
- Export live CSVs for risks, controls, audit observations, incidents, assets, vendors and tickets
- Download a formatted monthly PDF report
- Store scheduled-report definitions (name, type, cadence, recipients) for an external scheduler to run,
  since Compass has none built in

## Self-Service Portal

**Stakeholders:** Employee (User), Manager (Supervisor)

- Submit a helpdesk ticket or change request with attachments, and track its status
- See when a request was approved or rejected, and the reason for a rejection
- Acknowledge published policies and complete assigned security awareness training
- Change your own password, including when a forced expiry requires it
- As a Manager: provision, edit, suspend/reactivate and reset the password or recovery key of the
  Employees who report to you
- As a Manager: view every ticket and change request from your whole reporting downline (Team Requests)
- As a Manager: approve or reject pending requests from your direct reports only; an unactioned request
  escalates to the next Manager up after a configurable number of days
- Read and post in your assigned Message Groups, plus the default All Group everyone belongs to

## Vendor Portal

**Stakeholders:** Vendor (external, optional feature)

- Sign in with a portal-user account created from Third-Party Risk
- Open an assessment that has been sent to you, with its due date
- Answer each question (Yes, No, N/A, with a comment), attach evidence, and save progress at any time
- Submit the assessment once every scored question is answered; the form then locks
- Answer again only the specific questions GRC returns with a note; everything else stays locked
- See only a status for each assessment (Sent, In progress, Submitted, Returned, Completed); never a
  score, finding or rating, and never another vendor's data

## Message Groups

**Stakeholders:** Every signed-in user (configuration is an Admin process under Platform & Access, above)

- Open a group you belong to and read its message history, including the default All Group every user is
  auto-enrolled in and cannot leave
- Post a new message to a group, with an optional file attachment
- Receive a notification through the existing notification system whenever another member posts in one of
  your groups
