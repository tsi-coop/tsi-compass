# Self-Service Portal Guide

For Employees (`USER`) and Managers (`SUPERVISOR`). The portal is at `/selfservice/`; these users have no console access.

## Employees
- **New Helpdesk Ticket:** choose a category and subcategory, describe the issue, attach files. The ticket routes to whichever role owns that category (IT staff by default).
- **New Change Request:** request an IT change; it enters the normal change-management workflow.
- **My Requests:** status of everything you submitted, including when it was approved or rejected and, if rejected, why. A rejected item is marked clearly rather than left looking like an open request.
- **Policies:** read published policies and acknowledge them (your acknowledgement is recorded).
- **Security Awareness Training:** complete the training assigned through active campaigns.
- **Message Groups:** read and post in the groups an Admin has added you to, plus a default "All Group" everyone belongs to. Attach a file if you need to.
- Notifications appear in the portal when your requests change state or a group gets a new message.

## Managers
Managers can do everything an Employee can, plus:
- **My Team:** provision, edit, suspend or reactivate the Employees who report to you, reset their passwords or set a recovery passphrase.
- **Team Requests:** every ticket and change request raised by anyone in your reporting chain, at any status - this is visibility, separate from who can approve (below).
- **Approvals:** approve or reject pending tickets and change requests from the Employees who report to you *directly*. Only approved items reach IT. A request that sits unactioned long enough (Approval Escalation in Business Settings, default 2 days) also becomes visible and actionable to the next Manager up, so it doesn't stall if you're away.
- Managers sit in a chain of up to five levels (Manager-1 to Manager-5), but approval authority does not climb the whole chain by default - only your own direct reports, plus anything escalated to you.

## Turning on Manager approval
An Admin enables **Manager approval** in Platform and Access, Business Settings. From then on a request stays hidden from IT and GRC until the requester's immediate Manager approves it, and a rejection records a reason. If it's still pending after the configured Approval Escalation window, the next Manager up the chain can also act on it. Register the chain under Platform and Access, Managers.

## Password expiry
If an Admin has turned on Password Expiry (Business Settings), your password stops working after the configured number of days and you're sent to a dedicated Change Password screen on your next login - you can't do anything else until you set a new one.

## Getting an account
An Admin, or a Manager for their own team, provisions the account and passes on the temporary password. There is no email delivery. An Employee account must have a Manager ("Reports To") assigned at creation.
