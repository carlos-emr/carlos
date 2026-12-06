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
 *
 *   npm run test:preauth-dos-hardening-playwright
 *
 * Optional environment (the common contract is in lib/playwright-harness.js):
 *   PREAUTH_DOS_SCREENSHOT_DIR  directory under /tmp or workspace for PNG captures
 */
const zlib = require('node:zlib');
const {
  assert,
  buildArtifactPath,
  launchBrowser,
  login,
  newContext,
  readConfig,
  runCheck,
  wireStrictPage,
  assertStrictPage,
} = require('./lib/playwright-harness');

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
    const setCookies = resp.headersArray()
      .filter((h) => h.name.toLowerCase() === 'set-cookie')
      .map((h) => h.value);
    assert(
      !setCookies.some((c) => /JSESSIONID/i.test(c)),
      `anonymous locale probe ${path} minted a session cookie: ${JSON.stringify(setCookies)}`,
    );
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
  const oauthAnonCookies = oauthAnon.headersArray()
    .filter((h) => h.name.toLowerCase() === 'set-cookie')
    .map((h) => h.value);
  assert(
    !oauthAnonCookies.some((c) => /JSESSIONID/i.test(c)),
    `anonymous POST /ws/oauth/authorize minted a session cookie: ${JSON.stringify(oauthAnonCookies)}`,
  );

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
  const oauthOversizedCookies = oauthOversized.headersArray()
    .filter((h) => h.name.toLowerCase() === 'set-cookie')
    .map((h) => h.value);
  assert(
    !oauthOversizedCookies.some((c) => /JSESSIONID/i.test(c)),
    `oversized POST /ws/oauth/authorize minted a session cookie: ${JSON.stringify(oauthOversizedCookies)}`,
  );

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

  // Capture login page screenshot if requested before logging in.
  const context = await newContext(state.browser, config);
  const page = await context.newPage();
  const signals = wireStrictPage(page);

  await page.goto(app('/index?request_locale=en'), { waitUntil: 'domcontentloaded' });
  const cookiesPreLogin = await context.cookies();
  assert(
    !cookiesPreLogin.some((c) => c.name === 'JSESSIONID'),
    `visiting /index?request_locale=en minted JSESSIONID: ${JSON.stringify(cookiesPreLogin)}`,
  );
  if (screenshotDir) {
    await page.screenshot({
      path: buildArtifactPath(screenshotDir, 'preauth-login-no-session'),
      fullPage: true,
    });
  }

  // Normal clinical workflow: authenticate and verify authenticated heartbeat succeeds.
  await login(page, config);
  const authedHeartbeat = await context.request.get(app('/status/SessionHeartbeat'), {
    failOnStatusCode: false,
  });
  assert(authedHeartbeat.status() === 200, `expected 200 for authenticated heartbeat, got ${authedHeartbeat.status()}`);
  const authedBody = await authedHeartbeat.text();
  assert(authedBody.includes('"valid":true'), `expected valid:true authenticated heartbeat, got ${authedBody}`);

  if (screenshotDir) {
    await page.screenshot({
      path: buildArtifactPath(screenshotDir, 'authenticated-clinical-home'),
      fullPage: true,
    });
  }

  assertStrictPage(signals, 'preauth-dos-hardening');
  await anonContext.close();
  await context.close();

  return {
    localeNoSession: true,
    oauthAuthorizeStatus: oauthAnon.status(),
    soapMultipartStatus: soapMultipart.status(),
    soapGzipStatus: soapGzip.status(),
    multipartGetStatus: multipartGet.status(),
    authenticatedHeartbeat: true,
  };
}

if (require.main === module) {
  const state = {};
  runCheck({ name: 'preauth-dos-hardening', run: () => main(state), cleanup: () => cleanup(state) });
}
module.exports = { main, cleanup };
