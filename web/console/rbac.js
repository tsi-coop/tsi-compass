// Role-based access control — runs on every authenticated page.
// Reads the permissions map cached in localStorage at login time,
// hides nav links for modules the user cannot access, and
// redirects away from any page the user has no permission to visit.
(function () {
  var permsRaw = localStorage.getItem('permissions');
  if (!permsRaw) return; // permissions not yet loaded (e.g. first load race); API will 403 anyway

  var perms = {};
  try { perms = JSON.parse(permsRaw); } catch (e) { return; }

  // Maps every page filename to its GRC module key in role_permissions
  var PAGE_MODULE = {
    'platform.html':              'platform',
    'platform-users.html':        'platform',
    'platform-roles.html':        'platform',
    'platform-audit.html':        'platform',
    'platform-apikeys.html':      'platform',
    'platform-ticket-categories.html': 'platform',
    'platform-business-settings.html': 'platform',
    'platform-message-groups.html': 'platform',
    'governance.html':            'governance',
    'governance-policies.html':   'governance',
    'governance-committees.html': 'governance',
    'governance-attestations.html': 'governance',
    'risks.html':                 'risks',
    'risks-register.html':        'risks',
    'risks-vapt.html':            'risks',
    'risks-tprm.html':            'risks',
    'controls.html':              'controls',
    'controls-register.html':     'controls',
    'controls-frameworks.html':   'controls',
    'controls-exceptions.html':   'controls',
    'data-governance.html':            'data',
    'data-governance-principals.html': 'data',
    'data-governance-register.html':   'data',
    'data-governance-flows.html':      'data',
    'data-governance-ropa.html':       'data',
    'data-governance-dpia.html':       'data',
    'data-governance-discovery.html':  'data',
    'evidence.html':              'evidence',
    'evidence-audits.html':       'evidence',
    'evidence-findings.html':     'evidence',
    'evidence-locker.html':       'evidence',
    'operations.html':            'operations',
    'operations-assets.html':     'operations',
    'operations-changes.html':    'operations',
    'operations-vendors.html':    'operations',
    'operations-sbom.html':       'operations',
    'operations-cbom.html':       'operations',
    'operations-helpdesk.html':   'helpdesk',
    'incidents.html':             'incidents',
    'incidents-register.html':    'incidents',
    'incidents-knowledge.html':   'incidents',
    'incidents-training.html':    'incidents',
    'reports.html':               'reports'
  };

  // Guard current page — redirect before any page script fires
  var currentPage = window.location.pathname.split('/').pop().split('?')[0];
  var currentModule = PAGE_MODULE[currentPage];
  if (currentModule && perms[currentModule] === 'NONE') {
    window.location.replace('dashboard.html');
    return;
  }

  // Hide nav links (and their subnav siblings) for NONE-access modules
  var links = document.querySelectorAll('.nav a[href]');
  links.forEach(function (link) {
    var href = link.getAttribute('href').split('?')[0];
    var mod = PAGE_MODULE[href];
    if (mod && perms[mod] === 'NONE') {
      link.style.display = 'none';
    }
  });
}());

// "Message Groups" is its own real page within this shell (web/console/
// message-groups.html - a sibling self-service copy lives at
// web/selfservice/message-groups.html), visible to every console role
// unconditionally (nobody with console access has messagegroups:NONE -
// see db/26_message_groups.sql). The nav link is injected here rather
// than hand-edited into every console page, so it stays in exactly one
// place. Inserted right after the first nav link (Executive Dashboard) so
// it reads as a top-level item near the top of the sidebar, not an easy-to-
// miss last row below a long, page-specific subnav list.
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
