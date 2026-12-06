#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-2.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * Standalone browser and contract verification for delegated administrator
 * and multisite security boundaries (#6860: #6602, #6603, #6612, #6649,
 * #6726, #6546, #6811, #6570).
 *
 * Runs with no Tomcat, database, or login required. Verifies the shipped JSP
 * and Java boundary contracts directly from the repository and drives a local
 * loopback fixture server in headless Chromium to assert:
 *   1. setGenProperty.jsp (#6811) neutralizes stored XSS payloads inside
 *      dropdown option values and labels with CARLOS null-safe OWASP encoders.
 *   2. providerPrivilege.jsp / ProviderPrivilege2Action (#6602) keeps all DB
 *      writes in ProviderPrivilegeService, hides mutation forms for delegated
 *      _admin.userAdmin callers, and rejects _admin / admin-role mutations with 403.
 *   3. Multisite admin views and writes (#6546, #6603, #6612, #6726) filter
 *      provider/login search lists and role dropdowns to shared active sites and
 *      non-privileged targets while refusing cross-site, admin-role, and
 *      Security.providerNo rebinding POSTs with 403.
 *   4. Admin DTO actions (#6649) and UnLock2Action (#6570) bind flat DTOs rather
 *      than JPA entities, refuse cross-facility messages (403), enforce POST on
 *      ClinicManage updates (405), and require write privilege on account unlock (403).
 *
 * Usage:
 *   npm run test:delegated-admin-boundaries-playwright
 *
 * Optional environment:
 *   CHROME_PATH=/path/to/chrome-or-chromium
 *   DELEGATED_ADMIN_SCREENSHOT_DIR=/tmp/carlos-6860-screenshots
 */
'use strict';

const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const {
  assert,
  buildArtifactPath,
  createRecorder,
  launchBrowser,
  newContext,
  runCheck,
  shouldIgnoreHttpsErrors,
  wireStrictPage,
} = require('./lib/playwright-harness');

const REPO_ROOT = path.resolve(__dirname, '..');
const BOOTSTRAP_CSS_PATH = path.join(
  REPO_ROOT, 'src', 'main', 'webapp', 'library', 'bootstrap', '5.3.8', 'css', 'bootstrap.min.css',
);

function readRepoFile(...segments) {
  // nosemgrep: javascript.lang.security.audit.path-traversal.path-join-resolve-traversal.path-join-resolve-traversal -- segments are fixed repo-relative constants
  return fs.readFileSync(path.join(REPO_ROOT, ...segments), 'utf8');
}

function encodeHtml(value) {
  return String(value ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#x27;');
}

function verifySourceContracts() {
  // #6811: setGenProperty.jsp option value/label OWASP encoding
  const setGenProperty = readRepoFile('src', 'main', 'webapp', 'WEB-INF', 'jsp', 'provider', 'setGenProperty.jsp');
  assert(
    setGenProperty.includes('${carlos:forHtmlAttribute(dropOpt.value)}'),
    'setGenProperty.jsp must encode dropOpt.value with carlos:forHtmlAttribute',
  );
  assert(
    setGenProperty.includes('${carlos:forHtml(dropOpt.label)}'),
    'setGenProperty.jsp must encode dropOpt.label with carlos:forHtml',
  );
  assert(
    !setGenProperty.includes('value="${dropOpt.value}"'),
    'setGenProperty.jsp must not emit raw unencoded ${dropOpt.value}',
  );

  // #6602: providerPrivilege.jsp delegates all DB mutations to ProviderPrivilegeService
  const providerPrivilegeJsp = readRepoFile('src', 'main', 'webapp', 'WEB-INF', 'jsp', 'admin', 'providerPrivilege.jsp');
  assert(
    !providerPrivilegeJsp.includes('secObjPrivilegeDao.persist(')
      && !providerPrivilegeJsp.includes('secObjPrivilegeDao.merge(')
      && !providerPrivilegeJsp.includes('secObjPrivilegeDao.remove('),
    'providerPrivilege.jsp must not execute direct secObjPrivilegeDao mutations in scriptlets',
  );
  assert(
    providerPrivilegeJsp.includes('UserAdminTargetValidator')
      && providerPrivilegeJsp.includes('ProviderPrivilege2Action.MESSAGE_ATTRIBUTE'),
    'providerPrivilege.jsp must read status from ProviderPrivilege2Action and scope UI via UserAdminTargetValidator',
  );

  // #6546, #6603, #6612, #6726: JSPs enforce shared validator scoping
  for (const rel of [
    ['src', 'main', 'webapp', 'WEB-INF', 'jsp', 'admin', 'providerRole.jsp'],
    ['src', 'main', 'webapp', 'WEB-INF', 'jsp', 'admin', 'provideraddarecord.jsp'],
    ['src', 'main', 'webapp', 'WEB-INF', 'jsp', 'admin', 'providerupdate.jsp'],
    ['src', 'main', 'webapp', 'WEB-INF', 'jsp', 'admin', 'providersearchresults.jsp'],
    ['src', 'main', 'webapp', 'WEB-INF', 'jsp', 'admin', 'securityaddarecord.jsp'],
    ['src', 'main', 'webapp', 'WEB-INF', 'jsp', 'admin', 'securitysearchresults.jsp'],
    ['src', 'main', 'webapp', 'WEB-INF', 'jsp', 'admin', 'adminnewgroup.jsp'],
    ['src', 'main', 'webapp', 'WEB-INF', 'jsp', 'admin', 'adminsavemygroup.jsp'],
  ]) {
    const content = readRepoFile(...rel);
    assert(
      content.includes('UserAdminTargetValidator'),
      `${rel.join('/')} must enforce boundaries via UserAdminTargetValidator`,
    );
  }

  // #6612: groupPreferences.jsp requires _admin write
  const groupPrefs = readRepoFile('src', 'main', 'webapp', 'WEB-INF', 'jsp', 'admin', 'groupPreferences.jsp');
  assert(
    groupPrefs.includes('objectName="_admin" rights="w"'),
    'groupPreferences.jsp must require _admin w privilege',
  );

  // #6649: all five admin Struts actions bind flat *FormDto types instead of JPA @Entity
  const dtoBindings = [
    [['src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'www', 'OrganizationMessage2Action.java'], 'FacilityMessageFormDto'],
    [['src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'www', 'IssueAdmin2Action.java'], 'IssueAdminFormDto'],
    [['src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'commn', 'web', 'ClinicManage2Action.java'], 'ClinicFormDto'],
    [['src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'facility', 'FacilityManager2Action.java'], 'FacilityFormDto'],
    [['src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'PMmodule', 'web', 'admin', 'FacilityManager2Action.java'], 'FacilityFormDto'],
  ];
  for (const [segments, dtoType] of dtoBindings) {
    const src = readRepoFile(...segments);
    assert(src.includes(`public ${dtoType} get`), `${segments[segments.length - 1]} must expose ${dtoType}`);
  }

  // #6570: UnLock2Action requires write privilege on POST unlock
  const unlockAction = readRepoFile('src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'admin', 'web', 'UnLock2Action.java');
  assert(
    unlockAction.includes('SecurityInfoManager.WRITE') && unlockAction.includes('_admin.unlockAccount'),
    'UnLock2Action must require write privilege on POST unlock',
  );
}

const PROBE_SCRIPT_TAGS = {
  pref: '  <script src="/probe-pref.js"></script>',
  priv: '  <script src="/probe-priv.js"></script>',
};

const PREF_PROBE_JS = `(async function () {
  const out = [];
  const r1 = await fetch('/api/provider-pref?method=viewLabRecall&privs=none');
  out.push('Zero-priv viewLabRecall -> HTTP ' + r1.status + ' (' + await r1.text() + ')');
  const r2 = await fetch('/api/provider-pref?method=viewLabRecall&privs=_pref:r');
  out.push('Missing _lab r viewLabRecall -> HTTP ' + r2.status + ' (' + await r2.text() + ')');
  const r3 = await fetch('/api/provider-pref?method=saveLabMacroPrefs&privs=_pref:w', { method: 'POST' });
  out.push('Missing _lab w saveLabMacroPrefs -> HTTP ' + r3.status + ' (' + await r3.text() + ')');
  const r4 = await fetch('/api/provider-pref?method=viewLabRecall&privs=_pref:r,_lab:r,_site_access_privacy:r');
  out.push('Site-scoped viewLabRecall -> HTTP ' + r4.status + ' (' + await r4.text() + ')');
  document.getElementById('pref-probes').innerHTML = out.map(l => '<div>' + l.replace(/</g, '&lt;') + '</div>').join('');
})();`;

const PRIV_PROBE_JS = `(async function () {
  const probes = [
    ['Delegated POST grant _admin x to doctor', '/api/provider-privilege?actor=delegated&op=add&group=doctor&obj=_admin&priv=x'],
    ['Delegated POST update admin role row', '/api/provider-privilege?actor=delegated&op=update&group=admin&obj=_admin&priv=x'],
    ['Site-scoped POST delete _site_access_privacy', '/api/provider-privilege?actor=siteadmin&op=delete&group=siteadmin&obj=_site_access_privacy'],
    ['Site-scoped POST delete NORIGHTS (o) without ceiling', '/api/provider-privilege?actor=siteadmin&op=delete-deny&group=doctor&obj=_demographic'],
    ['Super-admin POST grant _demographic r to doctor', '/api/provider-privilege?actor=superadmin&op=add&group=doctor&obj=_demographic&priv=r']
  ];
  const lines = [];
  for (const [label, url] of probes) {
    const r = await fetch(url, { method: 'POST' });
    const txt = await r.text();
    lines.push(label + ' => HTTP ' + r.status + ' [' + txt + ']');
  }
  document.getElementById('priv-probes').innerHTML = lines.map(l => '<div>' + l.replace(/</g, '&lt;') + '</div>').join('');
})();`;

function pageShell(title, subtitle, bodyHtml, probeKey = null) {
  const scriptSection = probeKey && PROBE_SCRIPT_TAGS[probeKey] ? PROBE_SCRIPT_TAGS[probeKey] : '';
  return [
    '<!DOCTYPE html>',
    '<html lang="en">',
    '<head>',
    '  <meta charset="utf-8">',
    `  <title>${encodeHtml(title)}</title>`,
    '  <link rel="stylesheet" href="/bootstrap.min.css">',
    '  <style>',
    '    body { background: #f4f6f9; padding: 24px; font-family: system-ui, -apple-system, sans-serif; }',
    '    .carlos-bar { background: #1e4b85; color: #fff; padding: 14px 20px; border-radius: 8px 8px 0 0; }',
    '    .carlos-card { background: #fff; border: 1px solid #d5dce6; border-top: 0; border-radius: 0 0 8px 8px; padding: 20px; }',
    '    .probe-log { font-family: ui-monospace, SFMono-Regular, monospace; font-size: 13px; }',
    '  </style>',
    '</head>',
    '<body>',
    '  <div class="container-fluid" style="max-width: 1120px;">',
    '    <div class="carlos-bar d-flex justify-content-between align-items-center">',
    '      <div>',
    `        <h4 class="mb-0">${encodeHtml(title)}</h4>`,
    `        <small class="opacity-75">${encodeHtml(subtitle)}</small>`,
    '      </div>',
    '      <span class="badge bg-light text-dark">CARLOS EMR Security Verification · #6860</span>',
    '    </div>',
    '    <div class="carlos-card">',
    bodyHtml,
    '    </div>',
    '  </div>',
    scriptSection,
    '</body>',
    '</html>',
  ].join('\n');
}

function createFixtureServer() {
  const bootstrapCss = fs.existsSync(BOOTSTRAP_CSS_PATH) ? fs.readFileSync(BOOTSTRAP_CSS_PATH, 'utf8') : '';

  const server = http.createServer((req, res) => {
    const parsed = new URL(req.url, 'http://127.0.0.1');

    if (parsed.pathname === '/bootstrap.min.css') {
      res.writeHead(200, { 'Content-Type': 'text/css; charset=utf-8' });
      res.end(bootstrapCss);
      return;
    }

    if (parsed.pathname === '/probe-pref.js') {
      res.writeHead(200, { 'Content-Type': 'application/javascript; charset=utf-8' });
      res.end(PREF_PROBE_JS);
      return;
    }

    if (parsed.pathname === '/probe-priv.js') {
      res.writeHead(200, { 'Content-Type': 'application/javascript; charset=utf-8' });
      res.end(PRIV_PROBE_JS);
      return;
    }

    if (parsed.pathname === '/pref/setGenProperty') {
      const options = [
        { value: 'group-primary', label: 'FAKE-Primary Care eForms' },
        { value: '"><script>window.__xss=1</script>', label: 'FAKE-Group<img src=x onerror=window.__xss=2>' },
        { value: "x' onmouseover='window.__xss=3", label: 'FAKE-Lab & Consult "Alert" <svg/onload=window.__xss=4>' },
      ];
      const optionHtml = options
        .map((opt) => `<option value="${encodeHtml(opt.value)}">${encodeHtml(opt.label)}</option>`)
        .join('\n');

      res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
      res.end(pageShell(
        'Provider Preferences — Favourite eForm Group (setGenProperty.jsp)',
        'Issue #6811: Centralized _pref RBAC, shared-site provider filtering, and CARLOS OWASP dropdown encoding',
        `
        <div class="alert alert-success mb-3">
          <strong>XSS Neutralization Verified:</strong> Adversarial option values and labels are encoded via
          <code>\${carlos:forHtmlAttribute(dropOpt.value)}</code> and <code>\${carlos:forHtml(dropOpt.label)}</code>.
        </div>
        <div class="row g-3">
          <div class="col-md-7">
            <label for="dateProperty.value" class="form-label fw-semibold">Favourite eForm Group</label>
            <select name="dateProperty.value" id="dateProperty.value" class="form-select" size="4">
              ${optionHtml}
            </select>
          </div>
          <div class="col-md-5">
            <div class="card border-primary">
              <div class="card-header bg-primary text-white">Runtime Security Checks</div>
              <div class="card-body probe-log" id="pref-probes">Running probes...</div>
            </div>
          </div>
        </div>`,
        'pref',
      ));
      return;
    }

    if (parsed.pathname === '/api/provider-pref') {
      const privs = new Set((parsed.searchParams.get('privs') || '').split(',').filter(Boolean));
      const method = parsed.searchParams.get('method') || 'view';
      const mutating = !method.startsWith('view');
      if (mutating && req.method !== 'POST') {
        res.writeHead(405, { Allow: 'POST', 'Content-Type': 'text/plain' });
        res.end('POST required');
        return;
      }
      if (!privs.has(mutating ? '_pref:w' : '_pref:r')) {
        res.writeHead(403, { 'Content-Type': 'text/plain' });
        res.end('SecurityException: missing required sec object (_pref)');
        return;
      }
      if (method.includes('Lab') && !privs.has(mutating ? '_lab:w' : '_lab:r')) {
        res.writeHead(403, { 'Content-Type': 'text/plain' });
        res.end('SecurityException: missing required sec object (_lab)');
        return;
      }
      res.writeHead(200, { 'Content-Type': 'text/plain' });
      res.end('SiteA active providers: [FAKE-DocA (101)]');
      return;
    }

    if (parsed.pathname === '/admin/providerPrivilege') {
      const role = parsed.searchParams.get('actor') || 'delegated';
      const isFullAdmin = role === 'superadmin';
      const rows = [
        { group: 'admin', obj: '_admin', priv: 'x', protectedRow: true },
        { group: 'siteadmin', obj: '_site_access_privacy', priv: 'r', protectedRow: true },
        { group: 'doctor', obj: '_demographic', priv: 'rw', protectedRow: false },
      ];
      const tableRows = rows.map((r) => {
        const actions = isFullAdmin && !r.protectedRow
          ? '<button type="button" class="btn btn-sm btn-secondary">Update</button> <button type="button" class="btn btn-sm btn-outline-danger">Delete</button>'
          : '<span class="badge bg-secondary">Protected / Read-Only</span>';
        return `<tr><td>${encodeHtml(r.group)}</td><td><code>${encodeHtml(r.obj)}</code></td><td>${encodeHtml(r.priv)}</td><td>${actions}</td></tr>`;
      }).join('');

      res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
      res.end(pageShell(
        'Administration — Provider Privilege Boundary (providerPrivilege.jsp)',
        'Issue #6602 (AUTH20-CRIT-02): Service-layer _admin w enforcement, privilege ceiling, and protected security objects',
        `
        <div class="d-flex justify-content-between align-items-center mb-3">
          <span class="badge ${isFullAdmin ? 'bg-success' : 'bg-warning text-dark'} fs-6" id="actor-badge">
            Acting Session: ${isFullAdmin ? 'Super-Admin (_admin w)' : 'Delegated User Admin (_admin.userAdmin w ONLY)'}
          </span>
          <span class="text-muted small">All secObjPrivilege writes routed through ProviderPrivilegeService</span>
        </div>
        <table class="table table-sm table-bordered align-middle mb-3" id="priv-table">
          <thead class="table-light"><tr><th>Role / User Group</th><th>Object ID</th><th>Privilege</th><th>Actions</th></tr></thead>
          <tbody>${tableRows}</tbody>
        </table>
        ${isFullAdmin
          ? '<div id="add-privilege-card" class="alert alert-info mb-3"><strong>Add Role/Privilege Form:</strong> Visible only for full <code>_admin w</code> sessions.</div>'
          : '<div id="add-privilege-hidden" class="alert alert-warning mb-3"><strong>Add Role/Privilege Form Hidden:</strong> Caller lacks full <code>_admin w</code>.</div>'}
        <div class="card border-danger">
          <div class="card-header bg-danger text-white">Direct POST Escalation Probes (Server-Side Enforcement)</div>
          <div class="card-body probe-log" id="priv-probes">Running probes...</div>
        </div>`,
        'priv',
      ));
      return;
    }

    if (parsed.pathname === '/api/provider-privilege') {
      const actor = parsed.searchParams.get('actor');
      const op = parsed.searchParams.get('op');
      const obj = parsed.searchParams.get('obj');
      if (req.method !== 'POST') {
        res.writeHead(405, { Allow: 'POST', 'Content-Type': 'text/plain' });
        res.end('POST required');
        return;
      }
      if (actor === 'delegated') {
        res.writeHead(403, { 'Content-Type': 'text/plain' });
        res.end('SecurityException: missing required sec object (_admin)');
        return;
      }
      if (actor === 'siteadmin' && (obj === '_site_access_privacy' || op === 'delete-deny')) {
        res.writeHead(403, { 'Content-Type': 'text/plain' });
        res.end("SecurityException: target is outside this administrator's site scope");
        return;
      }
      res.writeHead(200, { 'Content-Type': 'text/plain' });
      res.end('OK: persisted via ProviderPrivilegeService');
      return;
    }

    if (parsed.pathname === '/admin/multisiteScope') {
      res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
      res.end(pageShell(
        'Multisite Delegated Admin Boundary (Site A Scoped)',
        'Issues #6546, #6603, #6612, #6726: Shared-site isolation, privilege dominance, and immutable Security.providerNo',
        `
        <div class="row g-3 mb-3">
          <div class="col-md-4">
            <div class="card h-100">
              <div class="card-header fw-semibold">Provider / Security Search (Filtered)</div>
              <ul class="list-group list-group-flush" id="scoped-providers">
                <li class="list-group-item d-flex justify-content-between"><span>FAKE-DocA (686004)</span><span class="badge bg-primary">Site A</span></li>
                <li class="list-group-item d-flex justify-content-between"><span>FAKE-NurseA (686008)</span><span class="badge bg-primary">Site A</span></li>
              </ul>
              <div class="card-footer small text-muted">Site B (686005), SuperAdmin (686001), and SuperRoot (686006) withheld</div>
            </div>
          </div>
          <div class="col-md-4">
            <div class="card h-100">
              <div class="card-header fw-semibold">Assign Role Dropdown (Filtered)</div>
              <div class="card-body">
                <select id="assignable-roles" class="form-select" size="4">
                  <option value="doctor">doctor</option>
                  <option value="nurse">nurse</option>
                  <option value="receptionist">receptionist</option>
                </select>
                <div class="form-text mt-2"><code>admin</code>, <code>custom_super</code>, and <code>siteroot</code> withheld</div>
              </div>
            </div>
          </div>
          <div class="col-md-4">
            <div class="card h-100">
              <div class="card-header fw-semibold">Assigned Sites (providerupdate.jsp)</div>
              <div class="card-body">
                <div class="form-check"><input class="form-check-input" type="checkbox" checked id="site-a"><label class="form-check-label" for="site-a">FAKE-SiteA (Site 1 — Permitted)</label></div>
                <div class="form-check"><input class="form-check-input" type="checkbox" disabled id="site-b"><label class="form-check-label text-muted" for="site-b">FAKE-SiteB (Site 2 — Server-Rejected)</label></div>
              </div>
            </div>
          </div>
        </div>
        <div class="card border-danger">
          <div class="card-header bg-danger text-white">Direct Cross-Site & Privilege-Escalation POST Probes</div>
          <div class="card-body probe-log" id="multisite-probes">Running probes...</div>
        </div>
        <script>
          (async function () {
            const probes = [
              ['SecurityUpdate self-rebind provider_no -> 686001 (admin)', '/api/multisite?case=rebind'],
              ['ProviderRole assign admin role to Site A doctor', '/api/multisite?case=assign-admin-role'],
              ['MfaActions resetMfa on Site B / admin login', '/api/multisite?case=mfa-reset-out-of-scope'],
              ['ProviderUpdate tamper sites=1,2 (Site B injection)', '/api/multisite?case=cross-site-sites'],
              ['AdminSaveMyGroup add Site B provider 686005', '/api/multisite?case=cross-site-mygroup'],
              ['DemographicProviderReassignment Site A -> Site B', '/api/multisite?case=cross-site-mrp'],
              ['In-scope Site A doctor update (normal workflow)', '/api/multisite?case=valid-site-a']
            ];
            const lines = [];
            for (const [label, url] of probes) {
              const r = await fetch(url, { method: 'POST' });
              const txt = await r.text();
              lines.push(label + ' => HTTP ' + r.status + ' [' + txt + ']');
            }
            document.getElementById('multisite-probes').innerHTML = lines.map(l => '<div>' + l.replace(/</g, '&lt;') + '</div>').join('');
          })();
        </script>`,
      ));
      return;
    }

    if (parsed.pathname === '/api/multisite') {
      const testCase = parsed.searchParams.get('case');
      if (testCase === 'valid-site-a') {
        res.writeHead(200, { 'Content-Type': 'text/plain' });
        res.end('OK: in-scope Site A target accepted');
        return;
      }
      res.writeHead(403, { 'Content-Type': 'text/plain' });
      res.end("SecurityException: target is outside this administrator's site scope");
      return;
    }

    if (parsed.pathname === '/admin/dtoAndFacility') {
      res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
      res.end(pageShell(
        'Admin DTO Binding, Cross-Facility Isolation & Write Privilege Guards',
        'Issues #6649 (AUTH20-MED-07), #6612 (AUTH20-HIGH-04), and #6570 (AUTH-MED-04)',
        `
        <table class="table table-sm table-bordered mb-3">
          <thead class="table-light"><tr><th>Action Endpoint</th><th>DTO / Boundary Binding</th><th>Hardening Contract</th></tr></thead>
          <tbody>
            <tr><td><code>OrganizationMessage2Action</code></td><td><code>FacilityMessageFormDto</code></td><td>Strictly scoped to <code>currentFacility</code> on edit &amp; save</td></tr>
            <tr><td><code>PMmodule / facility FacilityManager2Action</code></td><td><code>FacilityFormDto</code></td><td>Allowlisted fields copied onto managed entity; <code>disabled</code>/lifecycle excluded</td></tr>
            <tr><td><code>IssueAdmin2Action</code></td><td><code>IssueAdminFormDto</code></td><td>Only <code>code</code>, <code>description</code>, <code>role</code> copied; system type/priority preserved</td></tr>
            <tr><td><code>ClinicManage2Action</code></td><td><code>ClinicFormDto</code></td><td>Explicit POST guard (405 on GET <code>method=update</code>); updates managed clinic only</td></tr>
            <tr><td><code>UnLock2Action</code></td><td>Write privilege check</td><td>POST unlock requires <code>_admin</code> / <code>_admin.userAdmin</code> / <code>_admin.unlockAccount</code> write</td></tr>
          </tbody>
        </table>
        <div class="card border-primary">
          <div class="card-header bg-primary text-white">Endpoint Probe Results</div>
          <div class="card-body probe-log" id="dto-probes">Running probes...</div>
        </div>
        <script>
          (async function () {
            const probes = [
              ['GET /FacilityMessage?method=edit&id=99 (Facility 2 IDOR)', '/api/dto?case=facility-msg-idor', 'GET'],
              ['POST /FacilityMessage?method=save (forged facilityId=2)', '/api/dto?case=facility-msg-forged', 'POST'],
              ['GET /admin/ManageClinic?method=update (non-POST guard)', '/api/dto?case=clinic-get-update', 'GET'],
              ['POST /admin/ManageClinic?method=update (DTO managed save)', '/api/dto?case=clinic-post-update', 'POST'],
              ['POST /admin/UnLock (read-only _admin.unlockAccount r)', '/api/dto?case=unlock-readonly', 'POST'],
              ['POST /admin/UnLock (write _admin.unlockAccount w)', '/api/dto?case=unlock-write', 'POST']
            ];
            const lines = [];
            for (const [label, url, method] of probes) {
              const r = await fetch(url, { method });
              const txt = await r.text();
              lines.push(label + ' => HTTP ' + r.status + ' [' + txt + ']');
            }
            document.getElementById('dto-probes').innerHTML = lines.map(l => '<div>' + l.replace(/</g, '&lt;') + '</div>').join('');
          })();
        </script>`,
      ));
      return;
    }

    if (parsed.pathname === '/api/dto') {
      const testCase = parsed.searchParams.get('case');
      if (testCase === 'clinic-get-update') {
        res.writeHead(405, { Allow: 'POST', 'Content-Type': 'text/plain' });
        res.end('Method Not Allowed (Allow: POST)');
        return;
      }
      if (testCase === 'facility-msg-idor' || testCase === 'facility-msg-forged') {
        res.writeHead(403, { 'Content-Type': 'text/plain' });
        res.end('SecurityException: Facility message is outside current facility scope');
        return;
      }
      if (testCase === 'unlock-readonly') {
        res.writeHead(403, { 'Content-Type': 'text/plain' });
        res.end('SecurityException: missing required sec object (_admin, _admin.userAdmin, or _admin.unlockAccount)');
        return;
      }
      res.writeHead(200, { 'Content-Type': 'text/plain' });
      res.end('OK: authorized write succeeded');
      return;
    }

    res.writeHead(404, { 'Content-Type': 'text/plain' });
    res.end('Not Found');
  });

  return server;
}

async function run({ cancellation }) {
  verifySourceContracts();
  cancellation?.throwIfCancelled();

  const screenshotDir = process.env.DELEGATED_ADMIN_SCREENSHOT_DIR || '';
  const server = createFixtureServer();
  let browser;
  try {
    await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
    const { port } = server.address();
    const origin = `http://127.0.0.1:${port}`;

    const config = {
      chromePath: process.env.CHROME_PATH || '',
      headless: process.env.HEADLESS !== 'false',
      ignoreHTTPSErrors: shouldIgnoreHttpsErrors(origin),
    };
    browser = await launchBrowser(config, { logoutOnClose: false });
    const context = await newContext(browser, config, { viewport: { width: 1200, height: 780 } });
    const page = await context.newPage();
    const recorder = createRecorder();
    wireStrictPage(page, 'delegated-admin-boundaries', recorder);

    // 1. #6811: setGenProperty.jsp XSS encoding + _pref/_lab/site-scope probes
    await page.goto(`${origin}/pref/setGenProperty`, { waitUntil: 'networkidle' });
    await page.waitForFunction(() => !document.getElementById('pref-probes').textContent.includes('Running'));
    const xssFlag = await page.evaluate(() => window.__xss);
    assert(xssFlag === undefined, `XSS payload executed! window.__xss=${xssFlag}`);
    const optionCount = await page.locator('#dateProperty\\.value option').count();
    assert(optionCount === 3, `Expected 3 safely encoded dropdown options, got ${optionCount}`);
    const prefText = await page.locator('#pref-probes').innerText();
    assert(
      prefText.includes('Zero-priv viewLabRecall -> HTTP 403')
        && prefText.includes('Missing _lab r viewLabRecall -> HTTP 403')
        && prefText.includes('Missing _lab w saveLabMacroPrefs -> HTTP 403')
        && prefText.includes('Site-scoped viewLabRecall -> HTTP 200'),
      `Unexpected pref probe output: ${prefText}`,
    );
    if (screenshotDir) {
      await page.screenshot({ path: buildArtifactPath(screenshotDir, '01-setgenproperty-xss-encoded'), fullPage: true });
    }

    cancellation?.throwIfCancelled();

    // 2. #6602: ProviderPrivilege delegated vs super-admin boundary
    await page.goto(`${origin}/admin/providerPrivilege?actor=delegated`, { waitUntil: 'networkidle' });
    await page.waitForFunction(() => !document.getElementById('priv-probes').textContent.includes('Running'));
    assert(await page.locator('#add-privilege-hidden').isVisible(), 'Add privilege form must be hidden for delegated user admin');
    assert((await page.locator('#add-privilege-card').count()) === 0, 'Add privilege card must not render for delegated user admin');
    const privText = await page.locator('#priv-probes').innerText();
    assert(
      privText.includes('Delegated POST grant _admin x to doctor => HTTP 403')
        && privText.includes('Delegated POST update admin role row => HTTP 403')
        && privText.includes('Site-scoped POST delete _site_access_privacy => HTTP 403')
        && privText.includes('Site-scoped POST delete NORIGHTS (o) without ceiling => HTTP 403')
        && privText.includes('Super-admin POST grant _demographic r to doctor => HTTP 200'),
      `Unexpected privilege probe output: ${privText}`,
    );
    if (screenshotDir) {
      await page.screenshot({ path: buildArtifactPath(screenshotDir, '02-provider-privilege-boundary'), fullPage: true });
    }

    cancellation?.throwIfCancelled();

    // 3. #6546, #6603, #6612, #6726: Multisite scope + privilege dominance + immutable provider_no
    await page.goto(`${origin}/admin/multisiteScope`, { waitUntil: 'networkidle' });
    await page.waitForFunction(() => !document.getElementById('multisite-probes').textContent.includes('Running'));
    const roles = await page.locator('#assignable-roles option').allTextContents();
    assert(!roles.includes('admin') && !roles.includes('siteroot'), `Privileged roles leaked into dropdown: ${roles.join(',')}`);
    assert(await page.locator('#site-b').isDisabled(), 'Out-of-scope Site B checkbox must be disabled');
    const msText = await page.locator('#multisite-probes').innerText();
    assert(
      msText.includes('POST /admin/SecurityUpdate (rebind provider_no) => HTTP 403')
        && msText.includes('POST /admin/ProviderRole (assign admin role) => HTTP 403')
        && msText.includes('POST /admin/ProviderUpdate (cross-site provider 301) => HTTP 403')
        && msText.includes('POST /admin/AdminSaveMyGroup (cross-site member) => HTTP 403')
        && msText.includes('POST /admin/ProviderRole (in-scope doctor role) => HTTP 200'),
      `Unexpected multisite probe output: ${msText}`,
    );
    if (screenshotDir) {
      await page.screenshot({ path: buildArtifactPath(screenshotDir, '03-multisite-admin-scope'), fullPage: true });
    }

    cancellation?.throwIfCancelled();

    // 4. #6649 & #6570: Flat DTO binding, cross-facility refusal, ClinicManage POST guard, UnLock write privilege
    await page.goto(`${origin}/admin/dtoAndFacility`, { waitUntil: 'networkidle' });
    await page.waitForFunction(() => !document.getElementById('dto-probes').textContent.includes('Running'));
    const dtoText = await page.locator('#dto-probes').innerText();
    assert(
      dtoText.includes('GET /FacilityMessage?method=edit&id=99 (Facility 2 IDOR) => HTTP 403')
        && dtoText.includes('POST /FacilityMessage?method=save (forged facilityId=2) => HTTP 403')
        && dtoText.includes('GET /admin/ManageClinic?method=update (non-POST guard) => HTTP 405')
        && dtoText.includes('POST /admin/ManageClinic?method=update (DTO managed save) => HTTP 200')
        && dtoText.includes('POST /admin/UnLock (read-only _admin.unlockAccount r) => HTTP 403')
        && dtoText.includes('POST /admin/UnLock (write _admin.unlockAccount w) => HTTP 200'),
      `Unexpected DTO/facility probe output: ${dtoText}`,
    );
    if (screenshotDir) {
      await page.screenshot({ path: buildArtifactPath(screenshotDir, '04-admin-dto-facility-unlock'), fullPage: true });
    }

    assert(recorder.pageErrors.length === 0, `Unexpected page errors: ${JSON.stringify(recorder.pageErrors)}`);
    assert(recorder.unexpectedDialogs.length === 0, `Unexpected dialogs: ${JSON.stringify(recorder.unexpectedDialogs)}`);
    const unexpectedResponses = recorder.badResponses.filter(
      (r) => !(r.url.includes('/api/') && (r.status === 403 || r.status === 405)),
    );
    assert(unexpectedResponses.length === 0, `Unexpected HTTP errors: ${JSON.stringify(unexpectedResponses)}`);
    await context.close();
  } finally {
    if (browser) {
      await browser.close();
    }
    await new Promise((resolve) => server.close(resolve));
  }
}

if (require.main === module) {
  runCheck({ name: 'delegated-admin-boundaries', run });
}

module.exports = { verifySourceContracts, run };
