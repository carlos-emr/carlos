#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */

// Issue #6679: verify the packaged nginx front door scopes proxying strictly to
// /carlos while redirecting / and /favicon.ico and answering 404 on unknown
// top-level paths (and 400 on dot/matrix escape probes), and verify that
// authenticated CARLOS login works normally under hardened CATALINA_BASE and
// narrowed systemd ReadWritePaths.
//
// Optional environment:
//   FRONT_DOOR_ISOLATION_SCREENSHOT_DIR  directory to save verification PNGs
//                                        (demo/synthetic data only).

const fs = require('node:fs');
const path = require('node:path');
const {
  assert, assertNotErrorPage, assertStrictPage, createRecorder, launchBrowser,
  login, newContext, readConfig, runCheck,
} = require('./lib/playwright-harness');

const BLOCKED_TOP_LEVEL_PATHS = [
  '/other',
  '/evil/shell.jsp',
  '/ROOT/shell.jsp',
  '/carlos2/shell.jsp',
  '/carlos-evil/index.jsp',
  '/manager/html',
  '/drugref2/DrugrefService',
];

const NORMALIZATION_BYPASS_PROBES = [
  '/carlos/..;x/evil/shell.jsp',
  '/;x/evil/shell.jsp',
];

async function maybeShot(page, dir, filename) {
  if (!dir) return;
  fs.mkdirSync(dir, { recursive: true });
  await page.screenshot({ path: path.join(dir, filename), fullPage: true });
}

async function main() {
  const config = readConfig();
  const origin = new URL(config.baseUrl).origin;
  const screenshotDir = process.env.FRONT_DOOR_ISOLATION_SCREENSHOT_DIR || '';
  const recorder = createRecorder();
  const browser = await launchBrowser(config);
  try {
    const context = await newContext(browser, config);

    // 1. Top-level redirects (/ -> /carlos/ and /favicon.ico -> /carlos/images/favicon.ico).
    const rootResp = await context.request.fetch(`${origin}/`, { method: 'GET', maxRedirects: 0 });
    const rootStatus = rootResp.status();
    const rootLocation = rootResp.headers().location || '';
    await rootResp.dispose();
    assert(rootStatus === 302, `Expected GET / to return 302, got ${rootStatus}`);
    assert(rootLocation.endsWith('/carlos/'), `Expected GET / Location to end with /carlos/, got ${rootLocation}`);

    const favResp = await context.request.fetch(`${origin}/favicon.ico`, { method: 'GET', maxRedirects: 0 });
    const favStatus = favResp.status();
    const favLocation = favResp.headers().location || '';
    await favResp.dispose();
    assert(favStatus === 302, `Expected GET /favicon.ico to return 302, got ${favStatus}`);
    assert(favLocation.endsWith('/carlos/images/favicon.ico'),
      `Expected GET /favicon.ico Location to end with /carlos/images/favicon.ico, got ${favLocation}`);

    // 2. Bare /carlos renders the login page cleanly via the front door.
    const loginProbePage = await context.newPage();
    const bareResp = await loginProbePage.goto(`${origin}/carlos`, { waitUntil: 'domcontentloaded' });
    assert(bareResp && bareResp.status() === 200,
      `Expected GET /carlos to land on HTTP 200 login page, got ${bareResp ? bareResp.status() : 'no response'}`);
    await assertNotErrorPage(loginProbePage, 'bare /carlos login page');
    assert(await loginProbePage.locator('input[name="username"]').count() >= 1,
      'Login form username input missing at /carlos');
    await maybeShot(loginProbePage, screenshotDir, '01-carlos-login.png');
    await loginProbePage.close();

    // 3. Full authenticated login works under hardened CATALINA_BASE / ReadWritePaths.
    const page = await login(context, config, recorder);
    await assertNotErrorPage(page, 'authenticated CARLOS schedule');
    assertStrictPage(recorder);
    await maybeShot(page, screenshotDir, '02-carlos-authenticated.png');

    // 4. Unknown top-level paths outside /, /favicon.ico, and /carlos return
    // nginx's own 404 (not Tomcat's empty ErrorReportValve body).
    const blockedResults = [];
    for (const route of BLOCKED_TOP_LEVEL_PATHS) {
      const resp = await context.request.fetch(`${origin}${route}`, { method: 'GET', maxRedirects: 0 });
      const status = resp.status();
      const body = await resp.text();
      await resp.dispose();
      blockedResults.push({ route, status });
      console.log(`  GET ${route}: ${status}`);
      assert(status === 404, `Expected ${route} to return 404, got ${status}`);
      assert(/<center>nginx<\/center>/i.test(body),
        `Expected ${route} 404 response to be served by nginx at the front door, got body: ${body.slice(0, 120)}`);
    }

    // 5. Matrix/dot path-normalization escape attempts return nginx's own 400.
    const bypassResults = [];
    for (const route of NORMALIZATION_BYPASS_PROBES) {
      const resp = await context.request.fetch(`${origin}${route}`, { method: 'GET', maxRedirects: 0 });
      const status = resp.status();
      const body = await resp.text();
      await resp.dispose();
      bypassResults.push({ route, status });
      console.log(`  GET ${route}: ${status}`);
      assert(status === 400, `Expected ${route} to return 400, got ${status}`);
      assert(/<center>nginx<\/center>/i.test(body),
        `Expected ${route} 400 response to be served by nginx at the front door, got body: ${body.slice(0, 120)}`);
    }

    // 6. Optional visual proof of nginx 404 on an unknown top-level path.
    if (screenshotDir) {
      const deniedPage = await context.newPage();
      const deniedResp = await deniedPage.goto(`${origin}/evil/shell.jsp`, { waitUntil: 'domcontentloaded' });
      assert(deniedResp && deniedResp.status() === 404,
        `Expected browser GET /evil/shell.jsp to return 404, got ${deniedResp ? deniedResp.status() : 'none'}`);
      await maybeShot(deniedPage, screenshotDir, '03-blocked-top-level-404.png');
      await deniedPage.close();
    }

    return {
      rootStatus,
      favStatus,
      blockedResults,
      bypassResults,
    };
  } finally {
    await browser.close();
  }
}

if (require.main === module) runCheck({ name: 'front-door-context-isolation', run: main });
module.exports = { main };
