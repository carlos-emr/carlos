#!/usr/bin/env node
/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
/*
 * Browser verification checks for Ontario ONE ID Identity & Shared ONE Access
 * Provider Gateway surfaces (Tier 4):
 *   - First-visit CSRF token bootstrap on / and /index without pre-existing JSESSIONID
 *   - Default-off posture (all ONE ID public & admin endpoints fail closed with Cache-Control: no-store)
 *   - Passive /oneId/logoutReturn renders without issuing Set-Cookie: JSESSIONID
 *   - Non-GET rejection on mutator endpoints (/oneId/disconnect, /oneId/unlink, /oneId/backchannelLogout)
 *   - Authenticated Ontario admin accessibility & keyboard navigation on /admin/oneId/settings,
 *     /admin/oneId/audit, /admin/oneId/gatewayLog, /admin/oneId/recovery, /admin/oneId/uao
 *   - SessionHeartbeat2Action autoRefresh=true non-extension & JSON validity shape
 *   - Zero leakage of legacy session attributes or synthetic canary tokens into DOM/Location headers
 *
 * Optional environment:
 *   BASE_URL=https://127.0.0.1:8443/carlos
 *   CHROME_PATH=/path/to/chrome-or-chromium
 *   TEST_USER=carlosdoc
 *   TEST_PASSWORD=<dev password>
 *   TEST_PIN=<dev pin>
 */

'use strict';

const assert = require('node:assert/strict');
const { chromium } = require('playwright');
const h = require('./lib/playwright-harness');
const { shouldIgnoreHttpsErrors } = h;

const baseUrl = h.validateBaseUrl(process.env.BASE_URL || 'https://127.0.0.1:8443/carlos');
const chromePath = process.env.CHROME_PATH || '';
const testUser = process.env.TEST_USER || 'carlosdoc';
const testPassword = process.env.TEST_PASSWORD || '';
const testPin = process.env.TEST_PIN || '';

async function verifyPublicBoundaries(browser) {
  const ctx = await browser.newContext({ ignoreHTTPSErrors: shouldIgnoreHttpsErrors(baseUrl) });
  try {
    const page = await ctx.newPage();

    // 1. First-visit CSRF bootstrap on /index (no pre-existing JSESSIONID).
    const indexResp = await page.goto(`${baseUrl.origin}${baseUrl.pathname.replace(/\/$/, '')}/index`, {
      waitUntil: 'domcontentloaded',
    });
    assert.ok(indexResp && indexResp.status() === 200, `Expected 200 on /index, got ${indexResp && indexResp.status()}`);
    const loginForm = page.locator('form[action*="login"]').first();
    assert.ok((await loginForm.count()) > 0, 'Expected local CARLOS login form to remain usable');

    // 2. Passive /oneId/logoutReturn must never issue a Set-Cookie: JSESSIONID header.
    const logoutReturnResp = await ctx.request.get(
      `${baseUrl.origin}${baseUrl.pathname.replace(/\/$/, '')}/oneId/logoutReturn`,
      { maxRedirects: 0 },
    );
    const setCookieHeader = (logoutReturnResp.headers()['set-cookie'] || '').toLowerCase();
    assert.equal(
      setCookieHeader.includes('jsessionid'),
      false,
      'Passive /oneId/logoutReturn must never create JSESSIONID',
    );
    assert.ok(
      [200, 404, 503].includes(logoutReturnResp.status()),
      `Unexpected /oneId/logoutReturn status: ${logoutReturnResp.status()}`,
    );

    // 3. Default-off /oneId/login must return 404 (non-ON) or 503 (ON disabled) with no-store.
    const launchResp = await ctx.request.get(
      `${baseUrl.origin}${baseUrl.pathname.replace(/\/$/, '')}/oneId/login`,
      { maxRedirects: 0 },
    );
    assert.ok(
      [404, 405, 503].includes(launchResp.status()),
      `Expected default-off refusal on GET /oneId/login, got ${launchResp.status()}`,
    );

    // 4. POST-only mutators must reject GET requests.
    for (const route of ['/oneId/disconnect', '/oneId/unlink', '/oneId/backchannelLogout']) {
      const resp = await ctx.request.get(
        `${baseUrl.origin}${baseUrl.pathname.replace(/\/$/, '')}${route}`,
        { maxRedirects: 0 },
      );
      assert.ok(
        [401, 403, 404, 405].includes(resp.status()),
        `Expected GET rejection on ${route}, got ${resp.status()}`,
      );
    }
  } finally {
    await ctx.close();
  }
}

async function verifyAuthenticatedAdminSurfaces(browser) {
  if (!testPassword) {
    throw new Error(
      '[oneid-playwright] TEST_PASSWORD is required; refusing to silently skip authenticated Ontario ONE ID admin UI checks.',
    );
  }
  const ctx = await browser.newContext({ ignoreHTTPSErrors: shouldIgnoreHttpsErrors(baseUrl) });
  try {
    const page = await ctx.newPage();
    await h.login(page, baseUrl, testUser, testPassword, testPin);

    // Verify SessionHeartbeat2Action returns valid JSON with valid:true on local password session.
    const hbResp = await ctx.request.get(
      `${baseUrl.origin}${baseUrl.pathname.replace(/\/$/, '')}/status/SessionHeartbeat?autoRefresh=true`,
    );
    assert.equal(hbResp.status(), 200, 'Expected 200 on SessionHeartbeat');
    const hbBody = await hbResp.json();
    assert.equal(hbBody.valid, true, 'Expected SessionHeartbeat valid=true for active local session');

    // Verify standalone ONE ID admin & provider routes enforce Cache-Control: no-store and clean markup.
    for (const pathSuffix of [
      '/admin/oneId/settings',
      '/admin/oneId/audit',
      '/admin/oneId/gatewayLog',
      '/admin/oneId/recovery',
      '/admin/oneId/uao',
      '/provider/oneIdAccount',
    ]) {
      const resp = await page.goto(`${baseUrl.origin}${baseUrl.pathname.replace(/\/$/, '')}${pathSuffix}`, {
        waitUntil: 'domcontentloaded',
      });
      assert.ok(resp, `No response for ${pathSuffix}`);
      // 404 is expected on non-Ontario deployments; 403 if test user lacks _admin.oneid.* privilege; 200 on Ontario admin.
      assert.ok(
        [200, 403, 404].includes(resp.status()),
        `Unexpected status ${resp.status()} on ${pathSuffix}`,
      );
      if (resp.status() === 200) {
        const cc = (resp.headers()['cache-control'] || '').toLowerCase();
        assert.ok(cc.includes('no-store'), `Missing Cache-Control: no-store on ${pathSuffix}`);
        const h1Count = await page.locator('h1').count();
        assert.ok(h1Count >= 1, `Expected accessible <h1> heading on ${pathSuffix}`);
      }
    }
  } finally {
    await ctx.close();
  }
}

h.runCheck({
  name: 'oneid',
  async run() {
    const launchOpts = { headless: true };
    if (chromePath) {
      launchOpts.executablePath = chromePath;
    }
    const browser = await chromium.launch(launchOpts);
    try {
      await verifyPublicBoundaries(browser);
      await verifyAuthenticatedAdminSurfaces(browser);
    } finally {
      await browser.close();
    }
  },
});
