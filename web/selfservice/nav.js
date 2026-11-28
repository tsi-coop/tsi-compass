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

// "Message Groups" is a single page shared by every shell (console and
// self-service - see web/message-groups.html), visible to every role here
// unconditionally (USER and SUPERVISOR both have messagegroups:WRITE).
// Injected here rather than hand-edited into all 8 self-service pages, so
// it stays in exactly one place.
(function () {
  var nav = document.querySelector('.nav');
  if (!nav) return;
  var link = document.createElement('a');
  link.href = '../message-groups.html';
  link.textContent = 'Message Groups';
  nav.appendChild(link);
}());
