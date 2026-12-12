/*
 * api.js: every call of the LogGuard UI to the REST API goes through here (Student B, guide 13.2).
 *
 *   const alerts = await LogGuard.api.get('/api/alerts' + LogGuard.api.query({status: 'OPEN', page: 0}));
 *   await LogGuard.api.patch('/api/alerts/12', {status: 'ACKNOWLEDGED'});
 *
 * - sends and receives JSON; the session cookie goes with every call (same origin)
 * - 401, or a redirect to the login page (session expired): the browser goes to login.html?next=<this page>
 * - any other error: throws LogGuard.ApiError(status, error, message) with the server's message
 *   (403 = your role may not do this; the server always checks, hiding buttons is only cosmetic)
 *
 * LogGuard.ui: small display helpers shared by all pages (escape, dates, badges, error box).
 */
(function () {
  'use strict';

  class ApiError extends Error {
    constructor(status, error, message) {
      super(message);
      this.status = status;
      this.error = error;
    }
  }

  function goToLogin() {
    const next = location.pathname + location.search;
    location.href = 'login.html?next=' + encodeURIComponent(next);
  }

  async function request(method, path, body, options) {
    const opts = options || {};
    const init = { method: method, credentials: 'same-origin', headers: { 'Accept': 'application/json' } };
    if (body !== undefined) {
      init.headers['Content-Type'] = 'application/json';
      init.body = JSON.stringify(body);
    }

    let res;
    try {
      res = await fetch(path, init);
    } catch (e) {
      throw new ApiError(0, 'network', 'The LogGuard server cannot be reached');
    }

    const sessionLost = res.status === 401 || (res.redirected && res.url.indexOf('/login.html') >= 0);
    if (sessionLost && !opts.noRedirect) {
      goToLogin();
      throw new ApiError(401, 'unauthorized', 'Please log in');
    }
    if (res.status === 204) {
      return null;
    }

    const text = await res.text();
    let data = null;
    if (text) {
      try { data = JSON.parse(text); } catch (e) { data = null; }
    }
    if (!res.ok) {
      const fallback = res.status === 403 ? 'Your role is not allowed to do this' : (res.statusText || 'Request failed');
      throw new ApiError(res.status, data && data.error ? data.error : 'http_' + res.status,
                         data && data.message ? data.message : fallback);
    }
    return data;
  }

  /** {status: 'OPEN', page: 0, rule: ''} -> "?status=OPEN&page=0" (empty values are left out) */
  function query(params) {
    const q = new URLSearchParams();
    Object.keys(params || {}).forEach(function (k) {
      const v = params[k];
      if (v !== undefined && v !== null && v !== '') {
        q.append(k, v);
      }
    });
    const s = q.toString();
    return s ? '?' + s : '';
  }

  function escape(value) {
    return String(value === undefined || value === null ? '' : value)
      .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
  }

  const SEVERITY_CLASS = { LOW: 'bg-secondary', MEDIUM: 'bg-warning text-dark', HIGH: 'bg-danger', CRITICAL: 'bg-dark' };
  const STATUS_CLASS = { OPEN: 'bg-danger', ACKNOWLEDGED: 'bg-warning text-dark', RESOLVED: 'bg-success' };

  const ui = {
    escape: escape,
    /** ISO time -> local date and time, '' if empty */
    date: function (iso) { return iso ? new Date(iso).toLocaleString() : ''; },
    severityBadge: function (s) { return '<span class="badge ' + (SEVERITY_CLASS[s] || 'bg-light text-dark') + '">' + escape(s) + '</span>'; },
    statusBadge: function (s) { return '<span class="badge ' + (STATUS_CLASS[s] || 'bg-light text-dark') + '">' + escape(s) + '</span>'; },
    /** shows an error (ApiError or text) in the element #error (or the one given) */
    showError: function (err, id) {
      const el = document.getElementById(id || 'error');
      const msg = err && err.message ? err.message : String(err);
      if (el) { el.textContent = msg; el.classList.remove('d-none'); } else { alert(msg); }
    },
    clearError: function (id) {
      const el = document.getElementById(id || 'error');
      if (el) { el.textContent = ''; el.classList.add('d-none'); }
    }
  };

  window.LogGuard = Object.assign(window.LogGuard || {}, {
    ApiError: ApiError,
    goToLogin: goToLogin,
    ui: ui,
    api: {
      get: function (path, options) { return request('GET', path, undefined, options); },
      post: function (path, body, options) { return request('POST', path, body, options); },
      put: function (path, body, options) { return request('PUT', path, body, options); },
      patch: function (path, body, options) { return request('PATCH', path, body, options); },
      del: function (path, options) { return request('DELETE', path, undefined, options); },
      query: query
    }
  });
})();
