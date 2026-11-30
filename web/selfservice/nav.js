// Shared self-service topbar nav toggle — runs on every self-service page.
// Reveals the Supervisor-only "My Team" / "Team Tickets" / "Approvals" nav
// links when the logged-in role is SUPERVISOR. Kept in one file (rather than
// duplicated inline per page) so every page shows the same nav consistently.
(function () {
  if (localStorage.getItem('role') !== 'SUPERVISOR') return;
  var team = document.getElementById('nav-team');
  var teamTickets = document.getElementById('nav-team-tickets');
  var approvals = document.getElementById('nav-approvals');
  if (team) team.style.display = '';
  if (teamTickets) teamTickets.style.display = '';
  if (approvals) approvals.style.display = '';
}());

// "Message Groups" is its own real page within this shell (web/selfservice/
// message-groups.html - a sibling console copy lives at
// web/console/message-groups.html), visible to every role here
// unconditionally (USER and SUPERVISOR both have messagegroups:WRITE).
// The nav link is injected here rather than hand-edited into all 8
// self-service pages, so it stays in exactly one place. Inserted right
// after the first nav link (My Requests) so it's a prominent top item in
// the topbar, not whatever happens to be last after Policies/Training/the
// Supervisor-only links.
(function () {
  var nav = document.querySelector('.nav');
  if (!nav) return;
  var link = document.createElement('a');
  link.href = 'message-groups.html';
  link.textContent = 'Message Groups';
  var here = window.location.pathname.split('/').pop().split('?')[0];
  if (here === 'message-groups.html') link.className = 'active';
  var first = nav.querySelector('a');
  if (first) nav.insertBefore(link, first.nextSibling); else nav.appendChild(link);
}());
