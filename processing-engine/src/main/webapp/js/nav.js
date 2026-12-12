/*
 * nav.js: builds the top menu of every application page from GET /api/auth/me (Student B, guide 13.2).
 * Needs api.js first, and an element <nav id="nav"></nav> in the page.
 *
 * - "Users" is shown to ADMIN only; "Rules" to everyone (the analyst can read the rules, not edit them).
 * - <body data-role="ADMIN|ANALYST"> is set, so elements with class "admin-only" are hidden for analysts (app.css).
 * - LogGuard.ready: a Promise resolved with {username, role}. Page code starts with
 *       LogGuard.ready.then(function (me) { ... });
 *   If the user is not logged in, api.js has already sent the browser to the login page.
 */
(function () {
  'use strict';

  const LINKS = [
    { href: 'index.html', label: 'Overview' },
    { href: 'alerts.html', label: 'Alerts' },
    { href: 'logs.html', label: 'Logs' },
    { href: 'rules.html', label: 'Rules' },
    { href: 'users.html', label: 'Users', role: 'ADMIN' }
  ];

  function render(me) {
    const nav = document.getElementById('nav');
    if (!nav) {
      return;
    }
    const esc = LogGuard.ui.escape;
    const page = location.pathname.split('/').pop() || 'index.html';
    const items = LINKS
      .filter(function (l) { return !l.role || l.role === me.role; })
      .map(function (l) {
        const active = l.href === page ? ' active" aria-current="page' : '';
        return '<li class="nav-item"><a class="nav-link' + active + '" href="' + l.href + '">' + l.label + '</a></li>';
      })
      .join('');

    nav.className = 'navbar navbar-expand-md navbar-dark bg-dark mb-4';
    nav.innerHTML =
      '<div class="container-fluid">' +
      '  <a class="navbar-brand fw-bold" href="index.html">LogGuard</a>' +
      '  <button class="navbar-toggler" type="button" data-bs-toggle="collapse" data-bs-target="#nav-links"' +
      '          aria-controls="nav-links" aria-expanded="false" aria-label="Menu">' +
      '    <span class="navbar-toggler-icon"></span></button>' +
      '  <div class="collapse navbar-collapse" id="nav-links">' +
      '    <ul class="navbar-nav me-auto">' + items + '</ul>' +
      '    <span class="navbar-text me-3">' + esc(me.username) +
      '      <span class="badge bg-secondary ms-1">' + esc(me.role) + '</span></span>' +
      '    <button class="btn btn-outline-light btn-sm" id="logout" type="button">Log out</button>' +
      '  </div>' +
      '</div>';

    document.getElementById('logout').addEventListener('click', function () {
      LogGuard.api.post('/api/auth/logout')
        .catch(function () { /* already logged out: fine */ })
        .then(function () { location.href = 'login.html'; });
    });
  }

  LogGuard.ready = LogGuard.api.get('/api/auth/me').then(function (me) {
    LogGuard.me = me;
    document.body.dataset.role = me.role || '';
    render(me);
    return me;
  });
  LogGuard.ready.catch(function () { /* 401: api.js is already redirecting to the login page */ });
})();
