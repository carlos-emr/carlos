#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-2.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * You may redistribute it and/or modify it under version 2 of the License,
 * or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * End-to-end browser and HTTP verification for pre-authentication DoS hardening
 * (umbrella #6854: #6563, #6587, #6588, #6592, #6676, #6677).
 *
 * WHAT IT DRIVES
 *   1. Anonymous locale probes (#6587): GET /status/SessionHeartbeat?request_locale=en,
 *      /logoutPage?request_locale=en, and /loginfailed?request_locale=en each answer 200
 *      without setting a JSESSIONID cookie.
 *   2. Anonymous OAuth authorize POST (#6677): POST /ws/oauth/authorize without a session
 *      answers 401 (login_required) or 413/429 without setting a session cookie; oversized
 *      (>16 KiB) POST to /ws/oauth/authorize answers 413 (or 401 before body read).
 *   3. Inbound SOAP multipart and compressed probes (#6592, #6676): POST /ws/LoginService
 *      with Content-Type: multipart/related or Content-Encoding: gzip answers 415 (or 403/400
 *      if blocked earlier by front-door WAF), never 200/500.
 *   4. Unprotected multipart passthrough (#6563): unauthenticated multipart GET /index
 *      is not rejected with 400/413 by CSRFGuard.
 *   5. Normal clinical login workflow: logs in through the login page, verifies the
 *      authenticated heartbeat returns {"valid":true}, and optionally captures verification
 *      screenshots to PREAUTH_DOS_SCREENSHOT_DIR.
 *   6. JavaMelody JSP timing (#6588 review): when PREAUTH_DOS_MONITORING_URL names the
 *      loopback-only Tomcat /monitoring endpoint, the signed-in page's JSP renders appear in
 *      JavaMelody's JSP counter, proving CarlosMonitoringFilter kept JSP timing while it still
 *      never reads request bodies. /monitoring is refused at the nginx edge, so this step needs
 *      the direct loopback Tomcat URL; without it the result reports jspTiming "not-configured".
 *      web.xml also puts /monitoring behind BASIC auth (Tomcat role "monitoring") with a
 *      CONFIDENTIAL transport guarantee. The packaged tomcat-users.xml is deliberately empty, so
 *      an installed server needs a temporary monitoring account for this step; the devcontainer
 *      ships one. For a plain-http loopback URL the step sends X-Forwarded-Proto: https as nginx
 *      would, which Tomcat's RemoteIpValve honours only from a loopback caller.
 *
 *   npm run test:preauth-dos-hardening-playwright
 *
 * Optional environment (the common contract is in lib/playwright-harness.js):
 *   PREAUTH_DOS_SCREENSHOT_DIR  directory under /tmp or workspace for PNG captures
 *   PREAUTH_DOS_MONITORING_URL  loopback Tomcat JavaMelody URL, for example
 *                               http://127.0.0.1:18080/carlos/monitoring
 *   PREAUTH_DOS_MONITORING_USER, PREAUTH_DOS_MONITORING_PASSWORD
 *                               Tomcat account with the "monitoring" role (BASIC auth)
 */
const zlib = require('node:zlib');
const {
  assert,
  assertStrictPage,
  createRecorder,
  launchBrowser,
  login,
  newContext,
  readConfig,
  runCheck,
  screenshot,
  wireStrictPage,
} = require('./lib/playwright-harness');

function setCookieNames(response) {
  return response.headersArray()
    .filter(({ name }) => name.toLowerCase() === 'set-cookie')
    .map(({ value }) => value.match(/^\s*([!#$%&'*+.^_`|~\da-z-]+)\s*=/i)?.[1])
    .filter(Boolean);
}

/**
 * Reads JavaMelody's JSP counter and returns its total hits and the timed JSP views.
 * part=counterSummaryPerClass&counter=jsp exports that one counter as a list of requests
 * (aggregated by view, so "/WEB-INF/jsp/provider/providercontrol.jsp" is listed without
 * ".jsp"). Not the whole-collector export: it also serializes cache statistics and fails
 * part-way through without Ehcache, which the WAR does not ship. format=gson, not format=json:
 * JavaMelody's json format needs XStream, which the WAR does not ship either.
 */
async function jspCounterSnapshot(request, monitoringUrl, user, password) {
  const url = new URL(monitoringUrl);
  url.searchParams.set('format', 'gson');
  url.searchParams.set('period', 'tout');
  url.searchParams.set('part', 'counterSummaryPerClass');
  url.searchParams.set('counter', 'jsp');
  const headers = {};
  if (user) {
    headers.Authorization = `Basic ${Buffer.from(`${user}:${password}`).toString('base64')}`;
  }
  if (url.protocol === 'http:') {
    // The CONFIDENTIAL constraint redirects plain http; nginx marks its proxied requests https.
    headers['X-Forwarded-Proto'] = 'https';
    headers['X-Forwarded-Port'] = '443';
  }
  const resp = await request.get(url.toString(), { headers, failOnStatusCode: false, maxRedirects: 0 });
  assert(resp.status() === 200,
    `expected 200 from loopback ${url.pathname} (jsp counter), got ${resp.status()}`
    + (resp.status() === 401 ? ' (set PREAUTH_DOS_MONITORING_USER/PASSWORD to a "monitoring" role account)' : ''));
  const body = await resp.json();
  assert(Array.isArray(body), `JavaMelody's jsp counter export is not a list: ${JSON.stringify(body).slice(0, 200)}`);
  const views = body.filter((r) => r && typeof r.name === 'string');
  return {
    total: views.reduce((sum, r) => sum + (Number(r.hits) || 0), 0),
    names: views.map((r) => r.name),
  };
}

function assertNoSessionCookie(names, description) {
  assert(
    !names.some((name) => name.toUpperCase() === 'JSESSIONID'),
    `${description} minted a session cookie (cookie names: ${JSON.stringify(names)})`,
  );
}

async function cleanup(state) {
  if (state.browser) {
    await state.browser.close();
  }
}

async function main(state = {}) {
  const config = readConfig();
  const screenshotDir = process.env.PREAUTH_DOS_SCREENSHOT_DIR || '';
  state.browser = await launchBrowser(config);
  const app = (p) => `${config.baseUrl}${p}`.replace(/([^:])\/\/+/g, '$1/');

  // 1. Anonymous HTTP probes using a clean context with zero cookies.
  const anonContext = await newContext(state.browser, config);
  const anon = anonContext.request;

  // #6587: anonymous ?request_locale= must not mint an HttpSession or Set-Cookie: JSESSIONID.
  for (const path of [
    '/status/SessionHeartbeat?request_locale=en',
    '/logoutPage?request_locale=en',
    '/loginfailed?request_locale=en',
  ]) {
    const resp = await anon.get(app(path), { failOnStatusCode: false, maxRedirects: 0 });
    assert(resp.status() === 200, `expected 200 for ${path}, got ${resp.status()}`);
    assertNoSessionCookie(setCookieNames(resp), `anonymous locale probe ${path}`);
    if (path.startsWith('/status/SessionHeartbeat')) {
      const body = await resp.text();
      assert(body.includes('"valid":false'), `expected valid:false heartbeat, got ${body}`);
    }
  }

  // #6677: unauthenticated POST /ws/oauth/authorize must fail closed (401/413/429) without a session.
  const oauthAnon = await anon.post(app('/ws/oauth/authorize'), {
    failOnStatusCode: false,
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    data: 'oauth_token=synthetic&session_authenticity_token=none&oauthDecision=allow',
  });
  assert(
    [401, 403, 413, 429].includes(oauthAnon.status()),
    `expected 401/403/413/429 for anonymous POST /ws/oauth/authorize, got ${oauthAnon.status()}`,
  );
  assertNoSessionCookie(setCookieNames(oauthAnon), 'anonymous POST /ws/oauth/authorize');

  // #6677: oversized (>16 KiB) POST /ws/oauth/authorize must be rejected with 401/413/429 without a session.
  const oauthOversized = await anon.post(app('/ws/oauth/authorize'), {
    failOnStatusCode: false,
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    data: `oauth_token=synthetic&pad=${'A'.repeat(20_000)}`,
  });
  assert(
    [401, 403, 413, 429].includes(oauthOversized.status()),
    `expected 401/403/413/429 for oversized POST /ws/oauth/authorize, got ${oauthOversized.status()}`,
  );
  assertNoSessionCookie(setCookieNames(oauthOversized), 'oversized POST /ws/oauth/authorize');

  // #6676: inbound multipart SOAP POST must be rejected with 415 (or WAF 400/403), never 200/500.
  const soapMultipart = await anon.post(app('/ws/LoginService'), {
    failOnStatusCode: false,
    headers: { 'Content-Type': 'multipart/related; type="application/xop+xml"; boundary="b1"' },
    data: '--b1\r\nContent-Type: text/xml\r\n\r\n<soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/"><soap:Body/></soap:Envelope>\r\n--b1--\r\n',
  });
  assert(
    [400, 403, 415, 429].includes(soapMultipart.status()),
    `expected 415 (or WAF refusal) for multipart SOAP POST, got ${soapMultipart.status()}`,
  );

  // #6592: inbound gzip-compressed SOAP POST must be rejected with 415 (or WAF 400/403), never 200/500.
  const gzipBody = zlib.gzipSync('<soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/"><soap:Body/></soap:Envelope>');
  const soapGzip = await anon.post(app('/ws/LoginService'), {
    failOnStatusCode: false,
    headers: { 'Content-Type': 'text/xml; charset=UTF-8', 'Content-Encoding': 'gzip' },
    data: gzipBody,
  });
  assert(
    [400, 403, 415, 429].includes(soapGzip.status()),
    `expected 415 (or WAF refusal) for gzip SOAP POST, got ${soapGzip.status()}`,
  );

  // #6563: unprotected multipart GET must not be rejected with 400/413 by CSRFGuard.
  const multipartGet = await anon.get(app('/index'), {
    failOnStatusCode: false,
    headers: { 'Content-Type': 'multipart/form-data; boundary=unprotected' },
  });
  assert(
    multipartGet.status() === 200,
    `expected 200 for unprotected multipart GET /index, got ${multipartGet.status()}`,
  );

  // #6588 review: read JavaMelody's JSP counter before the browser renders anything, so the
  // check below proves this run's own JSP renders were timed.
  const monitoringUrl = process.env.PREAUTH_DOS_MONITORING_URL || '';
  const monitoringUser = process.env.PREAUTH_DOS_MONITORING_USER || '';
  const monitoringPassword = process.env.PREAUTH_DOS_MONITORING_PASSWORD || '';
  let jspBefore = null;
  if (monitoringUrl) {
    const parsed = new URL(monitoringUrl);
    assert(['127.0.0.1', 'localhost', '[::1]'].includes(parsed.hostname),
      'PREAUTH_DOS_MONITORING_URL must be a loopback URL: /monitoring only answers loopback callers');
    // An anonymous context: the loopback restriction and the monitoring account admit the
    // caller, never a clinical session.
    jspBefore = await jspCounterSnapshot(anon, monitoringUrl, monitoringUser, monitoringPassword);
  }

  // Capture login page screenshot if requested before logging in.
  const context = await newContext(state.browser, config);
  const recorder = createRecorder();
  const page = await context.newPage();
  wireStrictPage(page, 'anonymous-login', recorder);

  await page.goto(app('/index?request_locale=en'), { waitUntil: 'domcontentloaded' });
  const cookieNamesPreLogin = (await context.cookies()).map(({ name }) => name);
  assertNoSessionCookie(cookieNamesPreLogin, 'visiting /index?request_locale=en');
  await screenshot(page, screenshotDir, 'preauth-login-no-session');

  // Normal clinical workflow: authenticate and verify authenticated heartbeat succeeds.
  const signedInPage = await login(context, config, recorder);
  const authedHeartbeat = await context.request.get(app('/status/SessionHeartbeat'), {
    failOnStatusCode: false,
  });
  assert(authedHeartbeat.status() === 200, `expected 200 for authenticated heartbeat, got ${authedHeartbeat.status()}`);
  const authedBody = await authedHeartbeat.text();
  assert(authedBody.includes('"valid":true'), `expected valid:true authenticated heartbeat, got ${authedBody}`);

  await screenshot(signedInPage, screenshotDir, 'authenticated-clinical-home');

  // #6588 review: JavaMelody must still time the JSPs Struts forwards to for ordinary pages.
  let jspTiming = 'not-configured';
  if (jspBefore) {
    const jspAfter = await jspCounterSnapshot(anon, monitoringUrl, monitoringUser, monitoringPassword);
    assert(jspAfter.total > jspBefore.total,
      `JavaMelody timed no JSP render while the login and signed-in pages loaded (jsp hits ${jspBefore.total} -> ${jspAfter.total})`);
    assert(jspAfter.names.some((name) => name.startsWith('/WEB-INF/jsp/')),
      `JavaMelody's jsp counter lists no /WEB-INF/jsp view: ${JSON.stringify(jspAfter.names.slice(0, 10))}`);
    jspTiming = `recorded (${jspAfter.total - jspBefore.total} JSP render(s) during this check)`;
  }

  assertStrictPage(recorder);
  await anonContext.close();
  await context.close();

  return {
    localeNoSession: true,
    oauthAuthorizeStatus: oauthAnon.status(),
    soapMultipartStatus: soapMultipart.status(),
    soapGzipStatus: soapGzip.status(),
    multipartGetStatus: multipartGet.status(),
    authenticatedHeartbeat: true,
    jspTiming,
  };
}

if (require.main === module) {
  const state = {};
  runCheck({ name: 'preauth-dos-hardening', run: () => main(state), cleanup: () => cleanup(state) });
}
module.exports = { main, cleanup };
