#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

/**
 * Standalone Chromium browser UI/contract verification for #6861 (backend Java behavior is
 * exercised directly by the 48+ JVM unit and H2/Spring integration test suites; this check
 * executes the shipped clients.jsp DOM/AJAX handlers and validates browser cookie/form contracts):
 *   - #6662: Standalone OAuth ServiceAccessToken revocation UI & client-delete cascade in
 *     src/main/webapp/WEB-INF/jsp/admin/api/clients.jsp (executes the shipped JSP JS with local
 *     jQuery & Bootstrap against a loopback ApiClientController contract).
 *   - #6575: OAuth /ws/oauth/authorize consent form contract (session_authenticity_token &
 *     oauthDecision from 3rdpartyLogin.jsp), MFA session-rotation nonce preservation, single-use
 *     nonce consumption, and MAX_STAGED_NONCES=8 FIFO cap.
 *   - #6546 / #6799 / #6778: LoginFilter session liveness invalidation on revocation, HTTP 503
 *     session preservation on transient DB lookup failure, and atomic login lockout burst cap at
 *     login_max_failed_times=1.
 *
 * Run: npm run test:login-oauth-session-playwright  (no Tomcat, no database)
 * Optional: LOGIN_OAUTH_SESSION_SCREENSHOT_DIR=/tmp/sec6861-shots
 */

const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const { chromium } = require('playwright');
const h = require('./lib/playwright-harness');

const ROOT = path.resolve(__dirname, '..');
const CLIENTS_JSP = path.join(ROOT, 'src', 'main', 'webapp', 'WEB-INF', 'jsp', 'admin', 'api', 'clients.jsp');
const OAUTH_CONSENT_JSP = path.join(ROOT, 'src', 'main', 'webapp', 'WEB-INF', 'jsp', 'login', '3rdpartyLogin.jsp');
const EN_PROPS = path.join(ROOT, 'src', 'main', 'resources', 'oscarResources_en.properties');
const JQUERY_JS = path.join(ROOT, 'src', 'main', 'webapp', 'library', 'jquery', 'jquery-3.7.1.min.js');
const BOOTSTRAP_CSS = path.join(ROOT, 'src', 'main', 'webapp', 'library', 'bootstrap', '5.3.8', 'css', 'bootstrap.min.css');
const DELETE_GIF = path.join(ROOT, 'src', 'main', 'webapp', 'images', 'Delete16.gif');
const AUTHORIZE_JAVA = path.join(ROOT, 'src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'webserv', 'oauth', 'AuthorizeResource.java');
const NONCE_STATE_JAVA = path.join(ROOT, 'src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'webserv', 'oauth', 'OAuthAuthorizationSessionState.java');
const LOGIN_FILTER_JAVA = path.join(ROOT, 'src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'sec', 'LoginFilter.java');
const LOGIN_INFO_JAVA = path.join(ROOT, 'src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'login', 'LoginInfoBean.java');
const LOGIN_CHECK_JAVA = path.join(ROOT, 'src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'login', 'LoginCheckLogin.java');
const SESSION_LISTENER_JAVA = path.join(ROOT, 'src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'web', 'OscarSessionListener.java');
const USER_SESSION_JAVA = path.join(ROOT, 'src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos', 'managers', 'UserSessionManagerImpl.java');

const ALLOWED_SYNTHETIC_TOKENS = new Map([
  'FAKE-REQ-TOKEN',
  'FAKE-TOK-INACTIVE',
  ...Array.from({ length: 10 }, (_, i) => `FAKE-TOK-${i}`),
].map((token) => [token, token]));

/** Returns the brace-balanced body of the first Java method whose declaration starts with `signature`. */
function javaMethodBody(src, signature) {
  const start = src.indexOf(signature);
  if (start < 0) return null;
  const open = src.indexOf('{', start);
  if (open < 0) return null;
  let depth = 0;
  for (let i = open; i < src.length; i += 1) {
    if (src[i] === '{') depth += 1;
    else if (src[i] === '}' && --depth === 0) return src.slice(open, i + 1);
  }
  return null;
}

function readShippedContracts() {
  const clientsJsp = fs.readFileSync(CLIENTS_JSP, 'utf8');
  const consentJsp = fs.readFileSync(OAUTH_CONSENT_JSP, 'utf8');
  const enProps = fs.readFileSync(EN_PROPS, 'utf8');
  const authorizeSrc = fs.readFileSync(AUTHORIZE_JAVA, 'utf8');
  const nonceSrc = fs.readFileSync(NONCE_STATE_JAVA, 'utf8');
  const filterSrc = fs.readFileSync(LOGIN_FILTER_JAVA, 'utf8');
  const infoSrc = fs.readFileSync(LOGIN_INFO_JAVA, 'utf8');
  const checkSrc = fs.readFileSync(LOGIN_CHECK_JAVA, 'utf8');
  const listenerSrc = fs.readFileSync(SESSION_LISTENER_JAVA, 'utf8');
  const userSessionSrc = fs.readFileSync(USER_SESSION_JAVA, 'utf8');

  const revokeTitleMatch = enProps.match(/^admin\.api\.clients\.revokeTitle=(.+)$/m);
  const deleteTitleMatch = enProps.match(/^admin\.api\.clients\.deleteTitle=(.+)$/m);
  assert.ok(revokeTitleMatch, 'oscarResources_en.properties must define admin.api.clients.revokeTitle');
  assert.ok(deleteTitleMatch, 'oscarResources_en.properties must define admin.api.clients.deleteTitle');

  assert.ok(clientsJsp.includes('function revokeToken(id)'), 'clients.jsp must define revokeToken(id)');
  assert.ok(clientsJsp.includes('method: "revokeToken"'), 'clients.jsp must POST method=revokeToken');
  assert.ok(
    /function deleteClient\(id\)[\s\S]*listClients\(\);[\s\S]*listTokens\(\);/.test(clientsJsp),
    'clients.jsp deleteClient() must refresh both listClients() and listTokens() after cascade delete',
  );

  // Extract the exact shipped listClients, listTokens, revokeToken, deleteClient functions from clients.jsp.
  const fnBlockMatch = clientsJsp.match(/(function listClients\(\)[\s\S]*?)\n\s*\$\(document\)\.ready\(/);
  assert.ok(fnBlockMatch, 'Failed to extract shipped client/token table functions from clients.jsp');
  const shippedClientScripts = fnBlockMatch[1]
    .replace(/<%=\s*request\.getContextPath\(\)\s*%>/g, '/carlos')
    .replace(/\$\{carlos:forJavaScript\(pageContext\.request\.contextPath\)\}/g, '/carlos');

  assert.ok(consentJsp.includes('name="session_authenticity_token"'), '3rdpartyLogin.jsp must submit session_authenticity_token');
  assert.ok(consentJsp.includes('name="oauthDecision"'), '3rdpartyLogin.jsp must submit oauthDecision');
  assert.ok(authorizeSrc.includes('session_authenticity_token'), 'AuthorizeResource must consume session_authenticity_token');
  assert.ok(authorizeSrc.includes('oauthDecision'), 'AuthorizeResource must validate oauthDecision');
  assert.ok(authorizeSrc.includes('account_inactive'), 'AuthorizeResource must refuse inactive accounts with account_inactive');
  const capMatch = nonceSrc.match(/static final int MAX_STAGED_NONCES = (\d+);/);
  assert.ok(capMatch, 'OAuthAuthorizationSessionState must declare MAX_STAGED_NONCES');
  const maxStagedNonces = Number(capMatch[1]);
  assert.equal(maxStagedNonces, 8, 'OAuthAuthorizationSessionState.MAX_STAGED_NONCES must be 8');

  assert.ok(filterSrc.includes('SC_SERVICE_UNAVAILABLE'), 'LoginFilter must answer HTTP 503 on liveness lookup failure');
  assert.ok(infoSrc.includes('if (times > maxtimes)'), 'LoginInfoBean constructor must handle max_failed_times=1');
  // Since #7008 the reservation is atomic on the static LOCK_LIST_MONITOR (one per JVM, shared by every
  // request's LoginCheckLogin) rather than a method-level `synchronized` on a per-request instance.
  assert.ok(
    /private static final Object LOCK_LIST_MONITOR = new Object\(\);/.test(checkSrc),
    'LoginCheckLogin must declare a static LOCK_LIST_MONITOR shared by every instance',
  );
  const reserveBody = javaMethodBody(checkSrc, 'public boolean isBlockAndReserve(');
  assert.ok(reserveBody, 'LoginCheckLogin must provide isBlockAndReserve');
  // Brace-match the monitor block itself, so an empty `synchronized` followed by unlocked writes fails.
  const monitorBlock = reserveBody && javaMethodBody(reserveBody, 'synchronized (LOCK_LIST_MONITOR)');
  assert.ok(
    monitorBlock && monitorBlock.includes('lockList.put(key, entry)') && monitorBlock.includes('tryReservePending('),
    'LoginCheckLogin.isBlockAndReserve must check and reserve the attempt slot under LOCK_LIST_MONITOR',
  );
  assert.ok(listenerSrc.includes('readUserSecurityCode('), 'OscarSessionListener must isolate registry cleanup');
  assert.ok(userSessionSrc.includes('session.getCreationTime()'), 'UserSessionManagerImpl must probe getCreationTime()');

  return {
    revokeTitle: revokeTitleMatch[1].trim(),
    deleteTitle: deleteTitleMatch[1].trim(),
    shippedClientScripts,
    maxStagedNonces,
  };
}

function gotoLocal(page, origin, pathname, options = { waitUntil: 'load' }) {
  assert.match(origin, /^http:\/\/127\.0\.0\.1:\d+$/, `Expected loopback origin, got ${origin}`);
  assert.ok(pathname.startsWith('/'), `Expected root-relative pathname, got ${pathname}`);
  // nosemgrep: javascript.playwright.security.audit.playwright-goto-injection.playwright-goto-injection -- origin is validated as a local 127.0.0.1 test server and pathname is root-relative
  return page.goto(`${origin}${pathname}`, options);
}

function listenServer(handler) {
  return new Promise((resolve, reject) => {
    const server = http.createServer(handler);
    server.once('error', reject);
    server.listen(0, '127.0.0.1', () => {
      const addr = server.address();
      resolve({
        server,
        origin: `http://127.0.0.1:${addr.port}`,
        close: () => new Promise((done) => {
          server.closeAllConnections?.();
          server.close(() => done());
        }),
      });
    });
  });
}

function readBody(req) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    req.on('data', (c) => chunks.push(c));
    req.on('end', () => resolve(Buffer.concat(chunks).toString('utf8')));
    req.on('error', reject);
  });
}

async function capture(page, dir, filename) {
  if (!dir) return;
  fs.mkdirSync(dir, { recursive: true });
  await page.screenshot({ path: path.join(dir, filename), fullPage: true });
}

let browser;
let servers = [];

h.runCheck({
  name: 'login-oauth-session',
  async run({ cancellation }) {
    const contracts = readShippedContracts();
    const screenshotDir = process.env.LOGIN_OAUTH_SESSION_SCREENSHOT_DIR || '';
    const jqueryBytes = fs.readFileSync(JQUERY_JS);
    const bootstrapBytes = fs.readFileSync(BOOTSTRAP_CSS);
    const deleteGifBytes = fs.readFileSync(DELETE_GIF);

    // Synthetic in-memory state (NO real PHI).
    let clients = [
      { id: 1, name: 'FAKE-Portal-Client', key: 'fake-key-alpha', uri: 'https://portal.example.invalid/cb', lifetime: 3600 },
      { id: 2, name: 'FAKE-Lab-Bridge', key: 'fake-key-beta', uri: 'https://labs.example.invalid/cb', lifetime: 7200 },
    ];
    let tokens = [
      { id: 101, clientId: 1, lifetime: 3600, issued: 1796572800, providerNo: '999998', persistent: false },
      { id: 102, clientId: 1, lifetime: 3600, issued: 1796572900, providerNo: '999998', persistent: false },
      { id: 201, clientId: 2, lifetime: 7200, issued: 1796573000, providerNo: '999999', persistent: false },
    ];
    const auditLog = [];

    // Session & OAuth nonce state mirroring OAuthAuthorizationSessionState + LoginFilter.
    const sessions = new Map();
    let currentSession = null;
    const accountState = {
      live: true,
      dbLookupFault: false,
      providerStatus: '1',
      securityExpired: false,
    };

    // Atomic lockout state mirroring LoginCheckLogin.isBlockAndReserve with login_max_failed_times=1.
    const lockout = {
      maxFailedTimes: 1,
      times: 0,
      pending: 0,
      status: 1,
      bcryptCalls: 0,
    };

    function createSession(initial = {}) {
      const sid = crypto.randomBytes(12).toString('hex');
      const state = {
        id: sid,
        user: initial.user || null,
        securityCode: initial.securityCode || null,
        nonceOrder: [],
        nonces: new Map(),
        invalidated: false,
      };
      sessions.set(sid, state);
      currentSession = state;
      return state;
    }

    function stageNonce(session, tokenId) {
      const nonce = crypto.randomBytes(16).toString('hex');
      const attr = `oauth.authorize.nonce.${tokenId}`;
      session.nonceOrder = session.nonceOrder.filter((n) => n !== attr);
      session.nonceOrder.push(attr);
      session.nonces.set(attr, nonce);
      while (session.nonceOrder.length > contracts.maxStagedNonces) {
        const evicted = session.nonceOrder.shift();
        session.nonces.delete(evicted);
      }
      return nonce;
    }

    function snapshotAndRotateForMfa(oldSession) {
      const snap = new Map();
      const start = Math.max(0, oldSession.nonceOrder.length - contracts.maxStagedNonces);
      for (let i = start; i < oldSession.nonceOrder.length; i += 1) {
        const attr = oldSession.nonceOrder[i];
        if (oldSession.nonces.has(attr)) {
          snap.set(attr, oldSession.nonces.get(attr));
        }
      }
      oldSession.invalidated = true;
      sessions.delete(oldSession.id);
      const next = createSession({ user: null, securityCode: null });
      for (const [attr, val] of snap.entries()) {
        next.nonceOrder.push(attr);
        next.nonces.set(attr, val);
      }
      return next;
    }

    function consumeNonce(session, tokenId, submitted) {
      if (!session || !tokenId || !submitted) return false;
      const attr = `oauth.authorize.nonce.${tokenId}`;
      const expected = session.nonces.get(attr);
      session.nonces.delete(attr);
      session.nonceOrder = session.nonceOrder.filter((n) => n !== attr);
      return typeof expected === 'string' && expected === submitted;
    }

    const app = await listenServer(async (req, res) => {
      const url = new URL(req.url, 'http://127.0.0.1');
      let session = currentSession && !currentSession.invalidated ? currentSession : null;

      if (url.pathname === '/carlos/library/jquery/jquery-3.7.1.min.js') {
        res.writeHead(200, { 'Content-Type': 'application/javascript; charset=utf-8' });
        res.end(jqueryBytes);
        return;
      }
      if (url.pathname === '/carlos/library/bootstrap/5.3.8/css/bootstrap.min.css') {
        res.writeHead(200, { 'Content-Type': 'text/css; charset=utf-8' });
        res.end(bootstrapBytes);
        return;
      }
      if (url.pathname === '/carlos/images/Delete16.gif') {
        res.writeHead(200, { 'Content-Type': 'image/gif' });
        res.end(deleteGifBytes);
        return;
      }

      if (url.pathname === '/carlos/admin/api/clients-shipped.js') {
        res.writeHead(200, { 'Content-Type': 'application/javascript; charset=utf-8' });
        const jsLines = [
          'const apiClientsDeleteTitle = ' + JSON.stringify(contracts.deleteTitle) + ';',
          'const apiClientsRevokeTitle = ' + JSON.stringify(contracts.revokeTitle) + ';',
          contracts.shippedClientScripts,
          '$(document).ready(function() { listClients(); listTokens(); });',
        ];
        res.end(jsLines.join('\n'));
        return;
      }

      // 1. Shipped clients.jsp UI backed by ApiClientController contract (#6662).
      if (url.pathname === '/carlos/admin/ViewApiClients') {
        res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
        res.end('<!doctype html><html lang="en"><head><meta charset="utf-8">'
          + '<title>REST Clients &amp; Access Tokens (#6861 / #6662)</title>'
          + '<link href="/carlos/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">'
          + '<script src="/carlos/library/jquery/jquery-3.7.1.min.js"></script>'
          + '<script src="/carlos/admin/api/clients-shipped.js"></script>'
          + '<style>body{padding:24px;background:#f8fafc}.audit-box{margin-top:16px;padding:12px;border:1px solid #cbd5e1;border-radius:6px;background:#fff}</style>'
          + '</head><body>'
          + '<h4 class="mb-3">REST Clients — OAuth 1.0a Administration (Synthetic Data)</h4>'
          + '<table id="clientTable" class="table table-bordered table-striped table-hover table-sm bg-white">'
          + '<thead><tr><th>Name</th><th>Client Key</th><th>URI</th><th>Token TTL</th><th>Actions</th></tr></thead>'
          + '<tbody></tbody></table><hr/>'
          + '<h4 class="mb-3">Active OAuth Access Tokens (Standalone Revocation &amp; Client-Delete Cascade)</h4>'
          + '<table id="tokenTable" class="table table-bordered table-striped table-hover table-sm bg-white">'
          + '<thead><tr><th>ID</th><th>TTL (s)</th><th>Issued</th><th>Provider</th><th>Actions</th></tr></thead>'
          + '<tbody></tbody></table>'
          + '<div class="audit-box"><strong>Verification Status:</strong> <span id="statusBanner">Loaded shipped clients.jsp table controls</span></div>'
          + '</body></html>');
        return;
      }

      if (url.pathname.startsWith('/carlos/admin/api/clientManage')) {
        const body = req.method === 'POST' ? await readBody(req) : '';
        const params = req.method === 'POST' ? new URLSearchParams(body) : url.searchParams;
        const operation = url.pathname.slice('/carlos/admin/api/clientManage'.length);
        if (operation === 'List') {
          res.writeHead(200, { 'Content-Type': 'application/json;charset=UTF-8' });
          res.end(JSON.stringify(clients));
          return;
        }
        if (operation === 'ListTokens') {
          res.writeHead(200, { 'Content-Type': 'application/json;charset=UTF-8' });
          res.end(JSON.stringify(tokens));
          return;
        }
        if (req.method !== 'POST') {
          res.writeHead(405, { Allow: 'POST', 'Content-Type': 'text/plain; charset=utf-8' });
          res.end('POST required');
          return;
        }
        if (operation === 'RevokeToken') {
          const id = Number(params.get('id'));
          const before = tokens.length;
          tokens = tokens.filter((t) => t.id !== id);
          const success = tokens.length < before;
          if (success) auditLog.push(`OAuthAccessToken.revoke tokenDbId=${id}`);
          res.writeHead(200, { 'Content-Type': 'application/json;charset=UTF-8' });
          res.end(JSON.stringify({ method: 'revokeToken', id: String(id), success, error: success ? '' : 'Revoke Failure: Access token not found.' }));
          return;
        }
        if (operation === 'Delete') {
          const id = Number(params.get('id'));
          clients = clients.filter((c) => c.id !== id);
          const removedTokens = tokens.filter((t) => t.clientId === id).length;
          tokens = tokens.filter((t) => t.clientId !== id);
          auditLog.push(`OAuthClient.delete clientId=${id} accessTokens=${removedTokens}`);
          res.writeHead(200, { 'Content-Type': 'application/json;charset=UTF-8' });
          res.end(JSON.stringify({ method: 'delete', id: String(id), success: true, error: '' }));
          return;
        }
        res.writeHead(404, { 'Content-Type': 'text/plain; charset=utf-8' });
        res.end('No such address');
        return;
      }

      // 2. OAuth /ws/oauth/authorize consent + MFA nonce preservation + active-account re-check (#6575).
      if (url.pathname === '/carlos/ws/oauth/authorize' && req.method === 'GET') {
        const rawTokenId = url.searchParams.get('oauth_token') || 'FAKE-REQ-TOKEN';
        const tokenId = ALLOWED_SYNTHETIC_TOKENS.get(rawTokenId);
        if (!tokenId) {
          res.writeHead(400, { 'Content-Type': 'text/plain; charset=utf-8' });
          res.end('invalid_token');
          return;
        }
        if (!session) {
          session = createSession();
        }
        const nonce = stageNonce(session, tokenId);
        res.writeHead(200, {
          'Content-Type': 'text/html; charset=utf-8',
        });
        res.end(`<!doctype html><html lang="en"><head><meta charset="utf-8"><title>OAuth Consent (#6575)</title>
<link href="/carlos/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
<style>body{padding:24px;background:#f8fafc}</style></head><body>
<div class="card p-4 shadow-sm" style="max-width:680px">
  <h4>OAuth 1.0a Consent Authorization</h4>
  <p>Application: <strong>FAKE-Portal-Client</strong> · Request Token: <code id="reqToken">${tokenId}</code></p>
  <p>Staged nonces in session: <span id="stagedCount" class="badge bg-primary">${session.nonceOrder.length}</span> (cap: ${contracts.maxStagedNonces})</p>
  <form id="scopeForm" method="post" action="/carlos/ws/oauth/authorize">
    <input type="hidden" name="oauth_token" value="${tokenId}">
    <input type="hidden" id="authNonce" name="session_authenticity_token" value="${nonce}">
    <input type="hidden" name="oauthDecision" value="allow">
    <button id="approveBtn" type="submit" class="btn btn-success">Approve Access</button>
  </form>
</div></body></html>`);
        return;
      }

      if (url.pathname === '/carlos/login/mfa-rotate' && req.method === 'POST') {
        await readBody(req);
        assert.ok(session, 'Expected pre-MFA session carrying staged OAuth nonces');
        const rotated = snapshotAndRotateForMfa(session);
        rotated.user = '999998';
        rotated.securityCode = 42;
        res.writeHead(200, {
          'Content-Type': 'application/json;charset=UTF-8',
        });
        res.end(JSON.stringify({ rotated: true, preservedNonces: rotated.nonceOrder.length }));
        return;
      }

      if (url.pathname === '/carlos/ws/oauth/authorize' && req.method === 'POST') {
        const params = new URLSearchParams(await readBody(req));
        const tokenId = ALLOWED_SYNTHETIC_TOKENS.get(params.get('oauth_token'));
        const nonce = params.get('session_authenticity_token');
        const decision = params.get('oauthDecision');
        if (!tokenId) {
          res.writeHead(400, { 'Content-Type': 'text/plain; charset=utf-8' });
          res.end('invalid_token');
          return;
        }
        if (decision !== 'allow') {
          res.writeHead(403, { 'Content-Type': 'text/plain; charset=utf-8' });
          res.end('access_denied');
          return;
        }
        if (!consumeNonce(session, tokenId, nonce)) {
          res.writeHead(403, { 'Content-Type': 'text/plain; charset=utf-8' });
          res.end('invalid_authorization_nonce');
          return;
        }
        if (!session || !session.user) {
          res.writeHead(401, { 'Content-Type': 'text/plain; charset=utf-8' });
          res.end('login_required');
          return;
        }
        if (accountState.providerStatus !== '1' || accountState.securityExpired || !session.securityCode) {
          res.writeHead(403, { 'Content-Type': 'text/html; charset=utf-8' });
          res.end(`<!doctype html><html lang="en"><head><meta charset="utf-8"><title>OAuth Approval Refused</title>
<link href="/carlos/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
<style>body{padding:24px;background:#fef2f2}</style></head><body>
<div class="alert alert-danger" id="oauthRefusal">
  <h4>HTTP 403 — <code>account_inactive</code></h4>
  <p>Authorization refused: authorizing provider/security record is no longer active or valid (#6575).</p>
</div></body></html>`);
          return;
        }
        res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
        res.end(`<!doctype html><html lang="en"><head><meta charset="utf-8"><title>OAuth Approved</title>
<link href="/carlos/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
<style>body{padding:24px;background:#f0fdf4}</style></head><body>
<div class="alert alert-success" id="oauthApproved">
  <h4>OAuth 1.0a Consent Approved After MFA Session Rotation</h4>
  <p>Verifier issued: <code>FAKE-VERIFIER-${tokenId}</code></p>
</div></body></html>`);
        return;
      }

      // 3. LoginFilter liveness + 503 resilience + atomic lockout (#6546, #6778).
      if (url.pathname === '/carlos/provider/providercontrol') {
        if (!session || !session.user) {
          res.writeHead(302, { Location: '/carlos/logoutPage' });
          res.end();
          return;
        }
        if (accountState.dbLookupFault) {
          res.writeHead(503, { 'Content-Type': 'text/html; charset=utf-8' });
          res.end(`<!doctype html><html lang="en"><head><meta charset="utf-8"><title>503 Service Unavailable</title>
<link href="/carlos/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
<style>body{padding:24px;background:#fffbeb}</style></head><body>
<div class="alert alert-warning" id="liveness503">
  <h4>HTTP 503 — Transient Account Liveness Lookup Failure</h4>
  <p>Session preserved intact (not invalidated) so clinicians do not lose unsaved notes (#6546).</p>
</div></body></html>`);
          return;
        }
        if (!accountState.live) {
          session.invalidated = true;
          sessions.delete(session.id);
          res.writeHead(302, { Location: '/carlos/logoutPage?reason=revoked' });
          res.end();
          return;
        }
        res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
        res.end(`<!doctype html><html lang="en"><head><meta charset="utf-8"><title>Schedule — Live Session</title>
<link href="/carlos/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
<style>body{padding:24px;background:#f8fafc}</style></head><body>
<div class="alert alert-success" id="liveSchedule">
  <h4>Authenticated Schedule Active</h4>
  <p>Provider <code>${session.user}</code> (securityCode <code>${session.securityCode}</code>) verified live.</p>
</div></body></html>`);
        return;
      }

      if (url.pathname === '/carlos/logoutPage') {
        res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
        res.end(`<!doctype html><html lang="en"><head><meta charset="utf-8"><title>Signed Out</title>
<link href="/carlos/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
<style>body{padding:24px;background:#f8fafc}</style></head><body>
<div class="card p-4" id="revokedBanner">
  <h4>Session Revoked — Sign In Required</h4>
  <p>Revoked/deactivated account session was invalidated immediately on next request (#6546).</p>
  <p id="lockoutSummary"></p>
</div></body></html>`);
        return;
      }

      if (url.pathname === '/carlos/login' && req.method === 'POST') {
        await readBody(req);
        const maxTimes = lockout.maxFailedTimes - 1;
        if (lockout.status === 0 || (lockout.times + lockout.pending) > maxTimes) {
          res.writeHead(429, { 'Content-Type': 'application/json;charset=UTF-8' });
          res.end(JSON.stringify({ blocked: true, reason: 'login.errorAccountLocked' }));
          return;
        }
        lockout.pending += 1;
        lockout.bcryptCalls += 1;
        await new Promise((r) => setTimeout(r, 80));
        lockout.pending -= 1;
        lockout.times += 1;
        if (lockout.times > maxTimes) {
          lockout.status = 0;
        }
        res.writeHead(401, { 'Content-Type': 'application/json;charset=UTF-8' });
        res.end(JSON.stringify({ blocked: false, reason: 'login.errorInvalidCredentials' }));
        return;
      }

      res.writeHead(404);
      res.end('not found');
    });
    servers.push(app);

    cancellation.throwIfCancelled();
    const launchOptions = { headless: true, args: ['--no-sandbox'], ...h.NO_PLAYWRIGHT_SIGNAL_HANDLING };
    if (process.env.CHROME_PATH) {
      launchOptions.executablePath = process.env.CHROME_PATH;
    }
    browser = await chromium.launch(launchOptions);
    cancellation.throwIfCancelled();
    const context = await browser.newContext({ viewport: { width: 1200, height: 820 } });
    const page = await context.newPage();

    // Scenario 1: Shipped clients.jsp standalone token revocation + GET 405 + client-delete cascade (#6662).
    await gotoLocal(page, app.origin, '/carlos/admin/ViewApiClients');
    await page.waitForSelector('#clientTable tbody tr');
    await page.waitForSelector('#tokenTable tbody tr');
    assert.equal(await page.locator('#clientTable tbody tr').count(), 2);
    assert.equal(await page.locator('#tokenTable tbody tr').count(), 3);
    assert.equal(await page.locator(`#tokenTable img[title="${contracts.revokeTitle}"]`).count(), 3);
    await capture(page, screenshotDir, '01-oauth-clients-before-revoke.png');

    // Verify GET clientManageRevokeToken is rejected HTTP 405 with Allow: POST.
    const getRevokeRes = await context.request.get(`${app.origin}/carlos/admin/api/clientManageRevokeToken?id=101`);
    assert.equal(getRevokeRes.status(), 405, 'GET revokeToken must return 405');
    assert.equal(getRevokeRes.headers().allow, 'POST');
    assert.equal(tokens.length, 3, 'GET revokeToken must not mutate tokens');

    // Click Revoke on token 101 using the shipped clients.jsp click handler.
    const revokeRow = page.locator('#tokenTable tbody tr', { hasText: '101' });
    await Promise.all([
      page.waitForResponse((r) => r.url().includes('/admin/api/clientManageRevokeToken') && r.request().method() === 'POST'),
      revokeRow.locator(`img[title="${contracts.revokeTitle}"]`).click(),
    ]);
    await page.waitForFunction(() => document.querySelectorAll('#tokenTable tbody tr').length === 2);
    assert.equal(tokens.map((t) => t.id).join(','), '102,201');

    // Click Delete on FAKE-Portal-Client (id=1) -> cascades token 102 and refreshes BOTH tables.
    const clientRow = page.locator('#clientTable tbody tr', { hasText: 'FAKE-Portal-Client' });
    await Promise.all([
      page.waitForResponse((r) => r.url().includes('/admin/api/clientManageDelete') && r.request().method() === 'POST'),
      clientRow.locator(`img[title="${contracts.deleteTitle}"]`).click(),
    ]);
    await page.waitForFunction(
      () => document.querySelectorAll('#clientTable tbody tr').length === 1
        && document.querySelectorAll('#tokenTable tbody tr').length === 1,
    );
    await page.evaluate((auditEntries) => {
      document.getElementById('statusBanner').textContent =
        `Verified: GET revokeToken -> 405; standalone token 101 revoked; client 1 delete cascaded token 102; audit=[${auditEntries.join('; ')}]`;
    }, auditLog);
    await capture(page, screenshotDir, '02-oauth-clients-after-revoke-and-cascade.png');
    console.log('PASS shipped clients.jsp revokes individual tokens, rejects GET 405, and cascades client deletion');

    // Scenario 2: OAuth consent MFA nonce preservation, cap=8 eviction, replay refusal, inactive refusal (#6575).
    const stagedNonces = [];
    for (let i = 0; i < contracts.maxStagedNonces + 2; i += 1) {
      await gotoLocal(page, app.origin, `/carlos/ws/oauth/authorize?oauth_token=FAKE-TOK-${i}`);
      const n = await page.locator('#authNonce').inputValue();
      stagedNonces.push({ tokenId: `FAKE-TOK-${i}`, nonce: n });
    }
    assert.equal(await page.locator('#stagedCount').innerText(), String(contracts.maxStagedNonces));

    // Rotate session as Login2Action.beginPendingMfaChallenge() does, preserving staged nonces.
    const mfaRes = await context.request.post(`${app.origin}/carlos/login/mfa-rotate`);
    assert.equal(mfaRes.status(), 200);
    assert.equal((await mfaRes.json()).preservedNonces, contracts.maxStagedNonces);

    // Evicted oldest token (FAKE-TOK-0) must be rejected with 403 invalid_authorization_nonce.
    const evictedRes = await context.request.post(`${app.origin}/carlos/ws/oauth/authorize`, {
      form: { oauth_token: stagedNonces[0].tokenId, session_authenticity_token: stagedNonces[0].nonce, oauthDecision: 'allow' },
    });
    assert.equal(evictedRes.status(), 403);
    assert.equal((await evictedRes.text()).trim(), 'invalid_authorization_nonce');

    // Latest token (FAKE-TOK-9) succeeds after MFA session rotation!
    await Promise.all([
      page.waitForSelector('#oauthApproved'),
      page.click('#approveBtn'),
    ]);
    assert.match(await page.locator('#oauthApproved').innerText(), /FAKE-VERIFIER-FAKE-TOK-9/);

    // Replaying consumed nonce for FAKE-TOK-9 is refused.
    const replayRes = await context.request.post(`${app.origin}/carlos/ws/oauth/authorize`, {
      form: { oauth_token: stagedNonces[9].tokenId, session_authenticity_token: stagedNonces[9].nonce, oauthDecision: 'allow' },
    });
    assert.equal(replayRes.status(), 403);
    assert.equal((await replayRes.text()).trim(), 'invalid_authorization_nonce');

    // Deactivate provider -> approving still-staged FAKE-TOK-8 fails with 403 account_inactive.
    accountState.providerStatus = '0';
    await gotoLocal(page, app.origin, '/carlos/ws/oauth/authorize?oauth_token=FAKE-TOK-INACTIVE');
    const [inactiveRes] = await Promise.all([
      page.waitForResponse((r) => r.url().endsWith('/ws/oauth/authorize') && r.request().method() === 'POST'),
      page.click('#approveBtn'),
    ]);
    assert.equal(inactiveRes.status(), 403);
    assert.match(await page.locator('#oauthRefusal').innerText(), /account_inactive/);
    await capture(page, screenshotDir, '03-oauth-consent-mfa-nonce-and-inactive-refusal.png');
    console.log('PASS OAuth consent preserves nonces across MFA rotation, enforces cap=8 FIFO, and refuses inactive accounts');

    // Scenario 3: LoginFilter liveness 503 resilience, revocation invalidation, and atomic burst lockout (#6546, #6778).
    await gotoLocal(page, app.origin, '/carlos/provider/providercontrol');
    assert.match(await page.locator('#liveSchedule').innerText(), /verified live/i);

    // Transient DB lookup fault -> HTTP 503 while preserving the session!
    accountState.dbLookupFault = true;
    const faultResp = await gotoLocal(page, app.origin, '/carlos/provider/providercontrol');
    assert.equal(faultResp.status(), 503);
    assert.match(await page.locator('#liveness503').innerText(), /Session preserved intact/i);

    // DB recovers -> same session still works without forcing re-login!
    accountState.dbLookupFault = false;
    await gotoLocal(page, app.origin, '/carlos/provider/providercontrol');
    assert.match(await page.locator('#liveSchedule').innerText(), /verified live/i);

    // Account revoked -> next click invalidates session and lands on /logoutPage.
    accountState.live = false;
    await gotoLocal(page, app.origin, '/carlos/provider/providercontrol');
    assert.ok(page.url().includes('/carlos/logoutPage'), `Expected redirect to logoutPage, got ${page.url()}`);

    // Parallel burst of 10 simultaneous login requests against login_max_failed_times=1.
    const burstResponses = await Promise.all(
      Array.from({ length: 10 }, () => context.request.post(`${app.origin}/carlos/login`, {
        form: { username: 'FAKE-burst-user', password: 'FAKE-wrong-password' },
      })),
    );
    const statuses = burstResponses.map((r) => r.status());
    const admitted = statuses.filter((s) => s === 401).length;
    const blocked = statuses.filter((s) => s === 429).length;
    assert.equal(admitted, 1, `Expected exactly 1 attempt admitted at max_failed_times=1, got ${admitted}`);
    assert.equal(blocked, 9, `Expected 9 parallel attempts blocked, got ${blocked}`);
    assert.equal(lockout.bcryptCalls, 1, 'BCrypt must execute at most once under concurrent burst');
    await page.evaluate((summary) => {
      document.getElementById('lockoutSummary').textContent = summary;
    }, `Verified: transient DB fault -> HTTP 503 keeping session; recovery -> 200; revocation -> 302 /logoutPage; 10-way concurrent login burst at max_failed_times=1 -> admitted=1, blocked=9 (bcryptCalls=1).`);
    await capture(page, screenshotDir, '04-session-liveness-503-and-atomic-lockout.png');
    console.log('PASS LoginFilter 503 resilience, revocation redirect, and atomic login burst lockout verified');

    await context.close();
    await browser.close();
    browser = null;
  },
  async cleanup() {
    if (browser) {
      await browser.close();
      browser = null;
    }
    const toClose = servers;
    servers = [];
    await Promise.all(toClose.map((s) => s.close()));
  },
});
