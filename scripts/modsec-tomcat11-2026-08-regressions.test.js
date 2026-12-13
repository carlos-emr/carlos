/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
'use strict';

const assert = require('node:assert/strict');
const { spawnSync } = require('node:child_process');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const repo = path.join(__dirname, '..');
const read = (...p) => fs.readFileSync(path.join(repo, ...p), 'utf8');

test('carlos-emr-cert emits RFC 5280 IP: SAN for IPv4/IPv6 literals, includes IP:::1, and heals legacy DNS-only IP certs (W3B-D04-08)', () => {
  const scriptPath = path.join(repo, 'debian', 'assets', 'bin', 'carlos-emr-cert');
  const scriptBody = fs.readFileSync(scriptPath, 'utf8');
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-cert-san-'));
  try {
    // Source helper functions directly without running main().
    const dispatchIdx = scriptBody.indexOf('\ncase "${1:-status}" in');
    assert.ok(dispatchIdx > 0, 'carlos-emr-cert CLI dispatch marker found');
    const defsOnly = scriptBody.slice(0, dispatchIdx);
    const runSan = (name) => {
      const r = spawnSync('bash', ['-c', `${defsOnly}\nbuild_selfsigned_san "$1"`, '_', name], { encoding: 'utf8' });
      assert.equal(r.status, 0, r.stderr);
      return r.stdout;
    };
    assert.equal(runSan('192.168.1.50'), 'IP:192.168.1.50,DNS:localhost,IP:127.0.0.1,IP:::1');
    assert.equal(runSan('fd00::1'), 'IP:fd00::1,DNS:localhost,IP:127.0.0.1,IP:::1');
    assert.equal(runSan('[fd00::1]'), 'IP:fd00::1,DNS:localhost,IP:127.0.0.1,IP:::1');
    assert.equal(runSan('127.0.0.1'), 'DNS:localhost,IP:127.0.0.1,IP:::1');
    assert.equal(runSan('::1'), 'DNS:localhost,IP:127.0.0.1,IP:::1');
    assert.equal(runSan('localhost'), 'DNS:localhost,IP:127.0.0.1,IP:::1');
    assert.equal(runSan('emr.clinic.test'), 'DNS:emr.clinic.test,DNS:localhost,IP:127.0.0.1,IP:::1');
    assert.equal(runSan('256.1.1.1'), 'DNS:256.1.1.1,DNS:localhost,IP:127.0.0.1,IP:::1');

    // End-to-end openssl verification: legacy cert with DNS:192.168.1.50 is healed into IP:192.168.1.50 + IP:::1.
    const confDir = path.join(root, 'etc');
    const tlsDir = path.join(confDir, 'tls');
    fs.mkdirSync(tlsDir, { recursive: true });
    fs.writeFileSync(path.join(confDir, 'carlos-emr.env'), 'CARLOS_SERVER_NAME=192.168.1.50\n');
    fs.writeFileSync(path.join(tlsDir, 'mode'), 'selfsigned\n');

    const fullchain = path.join(tlsDir, 'fullchain.pem');
    const privkey = path.join(tlsDir, 'privkey.pem');
    const legacy = spawnSync('openssl', [
      'req', '-x509', '-newkey', 'rsa:2048', '-sha256', '-nodes', '-days', '825',
      '-subj', '/CN=192.168.1.50',
      '-addext', 'subjectAltName=DNS:192.168.1.50,DNS:localhost,IP:127.0.0.1',
      '-keyout', privkey, '-out', fullchain,
    ], { encoding: 'utf8' });
    assert.equal(legacy.status, 0, legacy.stderr);

    const heal = spawnSync('bash', ['-c', `
${defsOnly}
CONF_DIR=${JSON.stringify(confDir)}
TLS_DIR="\${CONF_DIR}/tls"
MODE_FILE="\${TLS_DIR}/mode"
FULLCHAIN="\${TLS_DIR}/fullchain.pem"
PRIVKEY="\${TLS_DIR}/privkey.pem"
STAPLING="\${CONF_DIR}/nginx/stapling.conf"
install() { command install -d "\${@: -1}"; }
fix_perms() { :; }
cmd_selfsigned
`], { encoding: 'utf8' });
    assert.equal(heal.status, 0, heal.stderr);
    assert.match(heal.stdout, /missing an IP SAN; regenerating/);

    const checkIp = spawnSync('openssl', ['x509', '-noout', '-checkip', '192.168.1.50', '-in', fullchain], { encoding: 'utf8' });
    assert.match(checkIp.stdout, /does match certificate/);
    const checkLoop6 = spawnSync('openssl', ['x509', '-noout', '-checkip', '::1', '-in', fullchain], { encoding: 'utf8' });
    assert.match(checkLoop6.stdout, /does match certificate/);
  } finally {
    fs.rmSync(root, { recursive: true, force: true });
  }
});

test('DashboardDisplay.jsp includes csrf-token.jspf unconditionally and dashboardDisplayController resolves token before POST (W3B-D17-01)', async () => {
  const jsp = read('src', 'main', 'webapp', 'WEB-INF', 'jsp', 'web', 'dashboard', 'display', 'DashboardDisplay.jsp');
  assert.match(jsp, /<%@\s*include\s+file="\/WEB-INF\/jspf\/csrf-token\.jspf"\s*%>/);
  assert.ok(jsp.indexOf('/WEB-INF/jspf/csrf-token.jspf') < jsp.indexOf('fn:length(providers)'),
    'csrf-token.jspf must be rendered unconditionally, outside the providers > 0 guard');

  const js = read('src', 'main', 'webapp', 'web', 'dashboard', 'display', 'dashboardDisplayController.js');
  const start = js.indexOf('function findCsrfToken()');
  assert.ok(start >= 0, 'findCsrfToken helper exists');
  const snippet = js.slice(start);

  const submittedForms = [];
  const tokenInput = { value: '' };
  let resolveReady;
  const readyPromise = new Promise((resolve) => { resolveReady = resolve; });

  const context = {
    ctx: '/carlos',
    dashboardProviderUrl: (u) => u,
    console: { warn: () => {}, error: () => {}, log: () => {} },
    window: { csrfTokenReady: readyPromise },
    document: {
      querySelectorAll: () => [tokenInput],
      createElement: (tag) => ({
        tag,
        children: [],
        appendChild(c) { this.children.push(c); },
        submit() { submittedForms.push(this); },
      }),
      body: { appendChild() {} },
    },
    Promise,
    Object,
    decodeURIComponent,
  };
  vm.createContext(context);
  vm.runInContext(snippet, context);

  // Trigger sendData before csrfTokenReady resolves (clinician with zero <form> elements).
  context.sendData('/web/dashboard/display/DrilldownDisplay', { method: 'getDrilldown', indicatorTemplateId: '5' }, null);
  assert.equal(submittedForms.length, 0, 'form waits for csrfTokenReady instead of submitting without token');

  tokenInput.value = 'ABCD-1234-EFGH-5678';
  resolveReady();
  await new Promise((r) => setTimeout(r, 10));

  assert.equal(submittedForms.length, 1, 'form submits once token is available');
  const csrfField = submittedForms[0].children.find((c) => c.name === 'CSRF-TOKEN');
  assert.equal(csrfField?.value, 'ABCD-1234-EFGH-5678');

  // When token fetch rejects, abort submission and alert the user instead of posting without CSRF-TOKEN.
  const failedForms = [];
  const alerts = [];
  const failContext = {
    ctx: '/carlos',
    dashboardProviderUrl: (u) => u,
    console: { warn: () => {}, error: () => {}, log: () => {} },
    alert: (msg) => alerts.push(msg),
    fetchCsrfToken: () => Promise.reject(new Error('network down')),
    window: { csrfTokenReady: Promise.reject(new Error('initial fetch failed')) },
    document: {
      querySelectorAll: () => [{ value: '' }],
      createElement: () => ({ children: [], appendChild(c) { this.children.push(c); }, submit() { failedForms.push(this); } }),
      body: { appendChild() {} },
    },
    Promise,
    Error,
    Object,
    decodeURIComponent,
  };
  vm.createContext(failContext);
  vm.runInContext(snippet, failContext);
  failContext.sendData('/web/dashboard/display/DrilldownDisplay', { method: 'getDrilldown', indicatorTemplateId: '5' }, null);
  await new Promise((r) => setTimeout(r, 10));
  assert.equal(failedForms.length, 0, 'form is not submitted when CSRF token cannot be fetched');
  assert.equal(alerts.length, 1, 'user receives a visible error when CSRF token fetch fails');
});

test('documentAnnotate.js compacts rounded ink points, guards MAX_BODY_BYTES before send, and avoids permanent state.uncertain lockout on non-JSON 4xx responses (W3B-D04-01)', () => {
  const js = read('src', 'main', 'webapp', 'js', 'documentAnnotate.js');
  assert.match(js, /var MAX_BODY_BYTES = 256 \* 1024;/);
  assert.match(js, /return roundCoord\(pt\[0\]\) \+ ',' \+ roundCoord\(pt\[1\]\);/);
  assert.match(js, /if \(!bodySizeWithinLimit\(body\)\)/);
  assert.match(js, /response\.status === 400 \|\| response\.status === 401[\s\S]*response\.status === 403/);
  assert.match(js, /return \{ok: false, data: \{success: false, retryable: true, error: null\}\}/);
});
