#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
 * Runs with no Tomcat, database, or login required. Only the source-contract
 * section reads shipped code: it checks the JSP and Java boundary contracts
 * directly from the repository. The browser section drives a local loopback
 * fixture server that models the expected responses, so it documents the
 * contract but cannot detect a regression in the running application; the
 * installed counterpart, delegated-admin-installed-playwright-checks.js, signs
 * in to a real deployment and proves the server-side refusals. It asserts:
 *   1. setLabRecallPrefs.jsp (#6811) offers the providers of the shared active sites, with their
 *      numbers and names encoded, and only to a user with the preference and the lab privilege.
 *   2. providerPrivilege.jsp / RoleController (#6602) keeps all DB
 *      writes in ProviderPrivilegeService, hides mutation forms for delegated
 *      _admin.userAdmin callers, and rejects _admin / admin-role mutations with 403.
 *   3. Multisite admin views and writes (#6546, #6603, #6612, #6726) filter
 *      provider/login search lists and role dropdowns to shared active sites and
 *      non-privileged targets while refusing cross-site, admin-role, mixed-intent,
 *      and Security.providerNo rebinding POSTs.
 *   4. Admin DTO actions (#6649) and UnLockController (#6570) bind flat DTOs rather
 *      than JPA entities, submit facility.id on facility edit forms, refuse
 *      cross-facility messages (403), enforce POST on ClinicManage updates (405),
 *      and require write privilege on account unlock (403).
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
  // #6811: the encoding of the names is tested on the drawn pages (LabPreferencesJspIntegrationTest)
  const providerSiteDao = readRepoFile('src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'commn', 'dao', 'ProviderSiteDaoImpl.java');
  assert(
    providerSiteDao.includes('st.status = 1'),
    'ProviderSiteDaoImpl.findActiveProvidersBySharedSites must exclude inactive sites (st.status = 1)',
  );

  // #6602: providerPrivilege.jsp delegates all DB mutations to ProviderPrivilegeService
  const providerPrivilegeJsp = readRepoFile('src', 'main', 'webapp', 'WEB-INF', 'jsp', 'admin', 'providerPrivilege.jsp');
  assert(
    !providerPrivilegeJsp.includes('secObjPrivilegeDao.persist(')
      && !providerPrivilegeJsp.includes('secObjPrivilegeDao.merge(')
      && !providerPrivilegeJsp.includes('secObjPrivilegeDao.remove('),
    'providerPrivilege.jsp must not execute direct secObjPrivilegeDao mutations in scriptlets',
  );
  const providerPrivilegeAssembler = readRepoFile(
    'src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'admin', 'web', 'ProviderPrivilegeViewModelAssembler.java',
  );
  assert(
    providerPrivilegeAssembler.includes('UserAdminTargetValidator')
      && providerPrivilegeJsp.includes('<c:forEach items="${privilegeResults}" var="result"')
      && providerPrivilegeJsp.includes('<carlos:encode value="${result}"/>'),
    'providerPrivilege.jsp must show the results of RoleController encoded and ProviderPrivilegeViewModelAssembler must scope UI via UserAdminTargetValidator',
  );

  // #6603 / #6546: every change of a role has its own address, so a request cannot ask for two of them, and
  // the address of the list refuses the names of the buttons; assignableRoleNames returns the
  // unfiltered list only to an unrestricted full admin (isFullAdmin and not site-scoped).
  const providerRoleController = readRepoFile('src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'admin', 'web', 'ProviderRoleController.java');
  assert(
    providerRoleController.includes('params = {"!submit", "!buttonUpdate", "!buttonSetPrimaryRole"}')
      && ['Add', 'Update', 'Delete', 'SetPrimary'].every(step => providerRoleController.includes(`@PostMapping("/admin/ProviderRole${step}")`)),
    'ProviderRoleController must give every change its own address and refuse the names of the buttons at the list',
  );
  for (const [file, call] of [['ProviderRoleListLoader', 'targets.filterAdministrableProviderNos('],
    ['ProviderRoleUpdateService', 'targets.mayAdministerProvider(']]) {
    assert(readRepoFile('src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'admin', 'service', `${file}.java`).includes(call),
      `${file} must enforce boundaries via UserAdminTargetValidator`);
  }
  const targetValidator = readRepoFile('src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'admin', 'service', 'UserAdminTargetValidator.java');
  const assignable = targetValidator.slice(targetValidator.indexOf('public List<String> assignableRoleNames('),
    targetValidator.indexOf('public boolean mayAssignRole('));
  assert(
    assignable.includes('boolean fullAdmin = isFullAdmin(actor);') && assignable.includes('if (fullAdmin && !siteScoped)')
      && assignable.includes('ADMIN_ROLE_NAME.equals(roleLower)')
      && targetValidator.includes('hasPrivilegeReadOnly'),
    'UserAdminTargetValidator.assignableRoleNames must withhold admin-granting roles from all but unrestricted full admins and evaluate $-scoped ceilings via hasPrivilegeReadOnly',
  );

  // #6546, #6603, #6612, #6726: the check of the provider forms, the JSPs and the assembler that prepares a page enforce shared validator scoping
  const providerForms = readRepoFile('src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'admin', 'service', 'ProviderRecordValidator.java');
  assert(
    providerForms.includes('targets.mayAdministerProvider(user, number)')
      && providerForms.includes('targets.mayAssignSites(user, form.workingSites())'),
    'ProviderRecordValidator must enforce boundaries via UserAdminTargetValidator',
  );
  for (const rel of [
    ['src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'admin', 'web', 'ProviderSearchViewModelAssembler.java'],
    ['src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'admin', 'web', 'SecurityAddFormViewModelAssembler.java'],
    ['src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'admin', 'web', 'LoginSearchViewModelAssembler.java'],
    ['src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'admin', 'web', 'AdminScheduleGroupViewModelAssembler.java'],
    ['src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'admin', 'service', 'AdminScheduleGroupService.java'],
  ]) {
    const content = readRepoFile(...rel);
    assert(
      content.includes('UserAdminTargetValidator'),
      `${rel.join('/')} must enforce boundaries via UserAdminTargetValidator`,
    );
  }

  // #6612: GroupPreferenceController requires _admin write
  const groupPrefsController = readRepoFile('src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'commn', 'web', 'GroupPreferenceController.java');
  assert(
    groupPrefsController.includes('@RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)'),
    'GroupPreferenceController must require _admin w privilege',
  );

  // #6649: the admin and clinical-program pages bind flat form types, never an entity, and edit forms submit explicit IDs
  for (const [name, form] of [['ClinicMessageController', 'ClinicMessageForm'], ['IssueAdminController', 'IssueAdminForm']]) {
    const src = readRepoFile('src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'www', `${name}.java`);
    assert(new RegExp(`@ModelAttribute\\("\\w+"\\) ${form} form`).test(src), `${name} must bind ${form}`);
  }
  for (const [controller, form] of [['ProgramAdminController', 'ProgramAdminForm'], ['ProgramReferralController', 'ProgramReferralForm']]) {
    const src = readRepoFile('src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'programs', 'web', `${controller}.java`);
    assert(src.includes(`@ModelAttribute ${form} form`), `${controller} must take a ${form}`);
  }
  const clinicManage = readRepoFile('src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'commn', 'web', 'ClinicManageController.java');
  assert(clinicManage.includes('@ModelAttribute ClinicForm form'), 'ClinicManageController.java must bind the form record ClinicForm');
  assert(!/@ModelAttribute Clinic\b/.test(clinicManage), 'ClinicManageController.java must not bind the entity Clinic');
  const programAdminFormJsp = readRepoFile('src', 'main', 'webapp', 'WEB-INF', 'jsp', 'programs', 'programAdminForm.jsp');
  assert(/<input type="hidden" name="id" value="\$\{carlos:forHtmlAttribute\(programForm\.id\)}"\/>/.test(programAdminFormJsp),
    'programAdminForm.jsp must submit the hidden id');

  // #6570: UnLockController requires write privilege on POST unlock
  const unlockAction = readRepoFile('src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'admin', 'web', 'UnLockController.java');
  assert(
    unlockAction.includes('SecurityInfoManager.WRITE') && unlockAction.includes('_admin.unlockAccount'),
    'UnLockController must require write privilege on POST unlock',
  );
}

function pageShell(title, subtitle, bodyHtml) {
  return `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <title>${encodeHtml(title)}</title>
  <link rel="stylesheet" href="/bootstrap.min.css">
  <style>
    body { background: #f4f6f9; padding: 24px; font-family: system-ui, -apple-system, sans-serif; }
    .carlos-bar { background: #1e4b85; color: #fff; padding: 14px 20px; border-radius: 8px 8px 0 0; }
    .carlos-card { background: #fff; border: 1px solid #d5dce6; border-top: 0; border-radius: 0 0 8px 8px; padding: 20px; }
    .probe-log { font-family: ui-monospace, SFMono-Regular, monospace; font-size: 13px; }
  </style>
</head>
<body>
  <div class="container-fluid" style="max-width: 1120px;">
    <div class="carlos-bar d-flex justify-content-between align-items-center">
      <div>
        <h4 class="mb-0">${encodeHtml(title)}</h4>
        <small class="opacity-75">${encodeHtml(subtitle)}</small>
      </div>
      <span class="badge bg-light text-dark">CARLOS EMR Security Verification · #6860</span>
    </div>
    <div class="carlos-card">
      ${bodyHtml}
    </div>
  </div>
</body>
</html>`;
}

async function renderProbeLines(page, containerId, probes) {
  const results = await page.evaluate(async ({ targetId, entries }) => {
    const container = document.getElementById(targetId);
    container.textContent = '';
    const observed = [];
    for (const entry of entries) {
      const res = await fetch(entry.url, { method: entry.method });
      const text = await res.text();
      const row = document.createElement('div');
      row.textContent = `${entry.label} => HTTP ${res.status} [${text}]`;
      container.appendChild(row);
      observed.push({ label: entry.label, expected: entry.expectedStatus, actual: res.status, text });
    }
    return observed;
  }, { targetId: containerId, entries: probes });
  for (const r of results) {
    assert(
      r.actual === r.expected,
      `Fixture probe "${r.label}" expected HTTP ${r.expected}, got HTTP ${r.actual} [${r.text}]`,
    );
  }
  return results;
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

    if (parsed.pathname === '/pref/labRecall') {
      const options = [
        { value: '101', label: 'FAKE-DocA, Provider' },
        { value: '"><script>window.__xss=1</script>', label: 'FAKE-DocB<img src=x onerror=window.__xss=2>' },
        { value: "x' onmouseover='window.__xss=3", label: 'FAKE-Doc & "Nurse" <svg/onload=window.__xss=4>' },
      ];
      const optionHtml = options
        .map((opt) => `<option value="${encodeHtml(opt.value)}">${encodeHtml(opt.label)}</option>`)
        .join('\n');

      res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
      res.end(pageShell(
        'Provider Preferences — Lab Recall (setLabRecallPrefs.jsp)',
        'Issue #6811: _pref and _lab privileges, shared-site provider filtering, and encoded provider names',
        `
        <div class="alert alert-success mb-3">
          <strong>XSS Neutralization Verified:</strong> Adversarial option values and labels are encoded via
          <code>\${carlos:forHtmlAttribute(colleague.providerNo)}</code> and
          <code>\${carlos:forHtmlContent(colleague.formattedName)}</code>.
        </div>
        <div class="row g-3">
          <div class="col-md-7">
            <label for="labRecallDelegate.value" class="form-label fw-semibold">Delegate</label>
            <select name="labRecallDelegate.value" id="labRecallDelegate.value" class="form-select" size="4">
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
      ));
      return;
    }

    if (['/api/viewLabRecallPreferences', '/api/saveLabMacroPreferences'].includes(parsed.pathname)) {
      const privs = new Set((parsed.searchParams.get('privs') || '').split(',').filter(Boolean));
      const level = parsed.pathname.startsWith('/api/save') ? 'w' : 'r';
      if (level === 'w' && req.method !== 'POST') {
        res.writeHead(405, { Allow: 'POST', 'Content-Type': 'text/plain' });
        res.end('POST required');
        return;
      }
      const missing = ['_pref', '_lab'].find((object) => !privs.has(`${object}:${level}`));
      if (missing) {
        res.writeHead(403, { 'Content-Type': 'text/plain' });
        res.end(`SecurityException: missing required sec object (${missing})`);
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
      if (actor === 'siteadmin' && (obj === '_site_access_privacy' || op === 'delete-deny' || op === 'update-deny')) {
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
          <div class="card-header bg-danger text-white">Direct Cross-Site &amp; Privilege-Escalation POST Probes</div>
          <div class="card-body probe-log" id="multisite-probes">Running probes...</div>
        </div>`,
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
      if (testCase === 'role-button-at-the-list') {
        res.writeHead(400, { 'Content-Type': 'text/plain' });
        res.end('Bad Request');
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
            <tr><td><code>IssueAdminController</code></td><td><code>IssueAdminFormDto</code></td><td>Only <code>code</code>, <code>description</code>, <code>role</code> copied; system type/priority preserved</td></tr>
            <tr><td><code>ClinicManageController</code></td><td><code>ClinicForm</code></td><td>POST only (405 on GET <code>ManageClinicUpdate</code>); updates managed clinic only</td></tr>
            <tr><td><code>UnLockController</code></td><td>Write privilege check</td><td>POST unlock requires <code>_admin</code> / <code>_admin.userAdmin</code> / <code>_admin.unlockAccount</code> write</td></tr>
          </tbody>
        </table>
        <div class="card border-primary">
          <div class="card-header bg-primary text-white">Endpoint Probe Results</div>
          <div class="card-body probe-log" id="dto-probes">Running probes...</div>
        </div>`,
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
    };
    browser = await launchBrowser(config, { logoutOnClose: false });
    const context = await newContext(browser, config, { viewport: { width: 1200, height: 780 } });
    const page = await context.newPage();
    const recorder = createRecorder();
    wireStrictPage(page, 'delegated-admin-boundaries', recorder);

    // 1. #6811: setLabRecallPrefs.jsp encoding fixture + per-probe expected HTTP statuses
    await page.goto(`${origin}/pref/labRecall`, { waitUntil: 'networkidle' });
    await renderProbeLines(page, 'pref-probes', [
      { label: 'Zero-priv viewLabRecallPreferences', url: '/api/viewLabRecallPreferences?privs=none', method: 'GET', expectedStatus: 403 },
      { label: 'Missing _lab r viewLabRecallPreferences', url: '/api/viewLabRecallPreferences?privs=_pref:r', method: 'GET', expectedStatus: 403 },
      { label: 'Missing _lab w saveLabMacroPreferences', url: '/api/saveLabMacroPreferences?privs=_pref:w', method: 'POST', expectedStatus: 403 },
      { label: 'Site-scoped viewLabRecallPreferences', url: '/api/viewLabRecallPreferences?privs=_pref:r,_lab:r,_site_access_privacy:r', method: 'GET', expectedStatus: 200 },
    ]);
    const xssFlag = await page.evaluate(() => window.__xss);
    assert(xssFlag === undefined, `XSS payload executed! window.__xss=${xssFlag}`);
    const optionCount = await page.locator('#labRecallDelegate\\.value option').count();
    assert(optionCount === 3, `Expected 3 safely encoded dropdown options, got ${optionCount}`);
    if (screenshotDir) {
      await page.screenshot({ path: buildArtifactPath(screenshotDir, '01-lab-recall-names-encoded'), fullPage: true });
    }

    cancellation?.throwIfCancelled();

    // 2. #6602: ProviderPrivilege delegated vs super-admin fixture (production Java enforcement tested in ProviderPrivilegeServiceUnitTest & UserAdminTargetValidatorIntegrationTest)
    await page.goto(`${origin}/admin/providerPrivilege?actor=delegated`, { waitUntil: 'networkidle' });
    await renderProbeLines(page, 'priv-probes', [
      { label: 'Delegated POST grant _admin x to doctor', url: '/api/provider-privilege?actor=delegated&op=add&group=doctor&obj=_admin&priv=x', method: 'POST', expectedStatus: 403 },
      { label: 'Delegated POST update admin role row', url: '/api/provider-privilege?actor=delegated&op=update&group=admin&obj=_admin&priv=x', method: 'POST', expectedStatus: 403 },
      { label: 'Site-scoped POST delete _site_access_privacy', url: '/api/provider-privilege?actor=siteadmin&op=delete&group=siteadmin&obj=_site_access_privacy', method: 'POST', expectedStatus: 403 },
      { label: 'Site-scoped POST overwrite NORIGHTS (o) without ceiling', url: '/api/provider-privilege?actor=siteadmin&op=update-deny&group=doctor&obj=_demographic', method: 'POST', expectedStatus: 403 },
      { label: 'Super-admin POST grant _demographic r to doctor', url: '/api/provider-privilege?actor=superadmin&op=add&group=doctor&obj=_demographic&priv=r', method: 'POST', expectedStatus: 200 },
    ]);
    assert(await page.locator('#add-privilege-hidden').isVisible(), 'Add privilege form must be hidden for delegated user admin');
    assert((await page.locator('#add-privilege-card').count()) === 0, 'Add privilege card must not render for delegated user admin');
    if (screenshotDir) {
      await page.screenshot({ path: buildArtifactPath(screenshotDir, '02-provider-privilege-boundary'), fullPage: true });
    }

    cancellation?.throwIfCancelled();

    // 3. #6546, #6603, #6612, #6726: Multisite scope + privilege dominance fixture
    await page.goto(`${origin}/admin/multisiteScope`, { waitUntil: 'networkidle' });
    await renderProbeLines(page, 'multisite-probes', [
      { label: 'SecurityUpdate self-rebind provider_no -> 686001 (admin)', url: '/api/multisite?case=rebind', method: 'POST', expectedStatus: 403 },
      { label: 'ProviderRole a button of an old page at the address of the list', url: '/api/multisite?case=role-button-at-the-list', method: 'POST', expectedStatus: 400 },
      { label: 'ProviderRole assign admin role to Site A doctor', url: '/api/multisite?case=assign-admin-role', method: 'POST', expectedStatus: 403 },
      { label: 'MfaActions resetMfa on Site B / admin login', url: '/api/multisite?case=mfa-reset-out-of-scope', method: 'POST', expectedStatus: 403 },
      { label: 'ProviderUpdate tamper sites=1,2 (Site B injection)', url: '/api/multisite?case=cross-site-sites', method: 'POST', expectedStatus: 403 },
      { label: 'AdminSaveMyGroup add Site B provider 686005', url: '/api/multisite?case=cross-site-mygroup', method: 'POST', expectedStatus: 403 },
      { label: 'In-scope Site A doctor update (normal workflow)', url: '/api/multisite?case=valid-site-a', method: 'POST', expectedStatus: 200 },
    ]);
    const roles = await page.locator('#assignable-roles option').allTextContents();
    assert(!roles.includes('admin') && !roles.includes('siteroot'), `Privileged roles leaked into dropdown: ${roles.join(',')}`);
    assert(await page.locator('#site-b').isDisabled(), 'Out-of-scope Site B checkbox must be disabled');
    if (screenshotDir) {
      await page.screenshot({ path: buildArtifactPath(screenshotDir, '03-multisite-admin-scope'), fullPage: true });
    }

    cancellation?.throwIfCancelled();

    // 4. #6649 & #6570: Flat DTO binding, cross-facility refusal, ClinicManage POST guard, UnLock write privilege fixture
    await page.goto(`${origin}/admin/dtoAndFacility`, { waitUntil: 'networkidle' });
    await renderProbeLines(page, 'dto-probes', [
      { label: 'GET /FacilityMessage?method=edit&id=99 (Facility 2 IDOR)', url: '/api/dto?case=facility-msg-idor', method: 'GET', expectedStatus: 403 },
      { label: 'POST /FacilityMessage?method=save (forged facilityId=2)', url: '/api/dto?case=facility-msg-forged', method: 'POST', expectedStatus: 403 },
      { label: 'GET /admin/ManageClinicUpdate (non-POST guard)', url: '/api/dto?case=clinic-get-update', method: 'GET', expectedStatus: 405 },
      { label: 'POST /admin/ManageClinicUpdate (form record managed save)', url: '/api/dto?case=clinic-post-update', method: 'POST', expectedStatus: 200 },
      { label: 'POST /admin/UnLockAccount (read-only _admin.unlockAccount r)', url: '/api/dto?case=unlock-readonly', method: 'POST', expectedStatus: 403 },
      { label: 'POST /admin/UnLockAccount (write _admin.unlockAccount w)', url: '/api/dto?case=unlock-write', method: 'POST', expectedStatus: 200 },
    ]);
    if (screenshotDir) {
      await page.screenshot({ path: buildArtifactPath(screenshotDir, '04-admin-dto-facility-unlock'), fullPage: true });
    }

    assert(recorder.pageErrors.length === 0, `Unexpected page errors: ${JSON.stringify(recorder.pageErrors)}`);
    assert(recorder.unexpectedDialogs.length === 0, `Unexpected dialogs: ${JSON.stringify(recorder.unexpectedDialogs)}`);
    const unexpectedResponses = recorder.badResponses.filter(
      (r) => !(r.url.includes('/api/') && (r.status === 400 || r.status === 403 || r.status === 405)),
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
