#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * HRM provider confidentiality statements were retired in 2026.08.0-alpha14 (the entity, DAO,
 * admin page, route and navigation links are gone). hospitalReportManager/hrm keeps the two old
 * method names and answers them with HTTP 410 Gone instead of falling through into the report
 * listing with a misleading 200. This check pins that contract from a real logged-in session, in both the
 * verb an old bookmark uses (GET) and the one the removed page posted (a CSRF-valid POST, so
 * the request reaches the controller rather than stopping at CSRFGuard). A GET of the save name
 * never reaches the controller: the method guard refuses it with 405 (#5105). The check also proves the
 * two things that must still work around it: the Administration panel offers no link to the
 * removed page, and the HRM report listing at the same address still answers.
 *
 * Read-only: nothing is written. Environment: BASE_URL, CHROME_PATH, TEST_USER, TEST_PASSWORD,
 * TEST_PIN, MYSQL_* (the workflow session opens its database runner for the login lookup).
 */
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { runWorkflow } = require('./lib/workflow-session');

const RETIRED = ['getConfidentialityStatement', 'saveConfidentialityStatement'];

async function workflow(s) {
  const hrm = `${s.config.baseUrl}/hospitalReportManager/hrm`;
  // The POST must carry this session's CSRF token, otherwise CSRFGuard answers 403 before
  // the controller runs and a regression that restored the old method dispatch would go unseen.
  // Read the master token the same way csrfTokenFetch.js does, from inside the logged-in
  // schedule page so the request is same-origin with the session cookie and a Referer.
  const csrfToken = await s.schedule.evaluate(async (ctx) => {
    const response = await fetch(`${ctx}/csrfguard`, { credentials: 'same-origin' });
    if (!response.ok) return '';
    const match = (await response.text()).match(/masterTokenValue\s*=\s*["']([^"']+)["']/);
    return match ? match[1] : '';
  }, new URL(s.config.baseUrl).pathname.replace(/\/$/, ''));
  h.assert(csrfToken, 'Could not read the session CSRF token from /csrfguard');
  await s.step('retired statement operations are refused on GET and answer 410 on a CSRF-valid POST', async () => {
    for (const method of RETIRED) {
      const get = await s.context.request.get(`${hrm}?method=${method}&providerNo=${encodeURIComponent(s.provider)}`,
        { maxRedirects: 0, failOnStatusCode: false });
      // HttpMethodGuardFilter refuses a GET whose method value starts with a write name (save...)
      // with 405 before the controller runs (#5105); the read-style name reaches the controller's 410.
      const expected = /^save/i.test(method) ? 405 : 410;
      h.assert(get.status() === expected, `GET method=${method} answered ${get.status()}, expected ${expected}`);
      const post = await s.context.request.post(hrm, {
        form: { method, providerNo: s.provider, statement: 'no longer stored', 'CSRF-TOKEN': csrfToken },
        headers: { Referer: `${s.config.baseUrl}/hospitalReportManager/hrm` },
        maxRedirects: 0, failOnStatusCode: false,
      });
      h.assert(post.status() === 410,
        `CSRF-valid POST method=${method} answered ${post.status()}, expected 410`);
      h.assert(!/"recordsTotal"|"data"\s*:/.test(await post.text()),
        `POST method=${method} fell through into the report listing`);
    }
  });
  await s.step('the report listing served at the same address still answers', async () => {
    const list = await s.context.request.get(`${hrm}?start=0&length=5`, { maxRedirects: 0, failOnStatusCode: false });
    h.assert(list.status() === 200, `HRM listing answered ${list.status()}`);
    const body = await list.text();
    h.assert(/"recordsTotal"|"data"/.test(body), 'HRM listing did not return its DataTables JSON');
  });
  await s.step('the Administration panel no longer links the removed statement page', async () => {
    const { page: admin } = await ui.clickOpensPopupOrNavigates(s.schedule, s.schedule.locator('#admin-panel, #admin2').first(),
      { context: s.context, recorder: s.recorder, label: 'hrm-admin' });
    await admin.locator('a.xlink').first().waitFor({ state: 'attached' });
    const stale = await admin.locator('a[rel*="ConfidentialityStatement" i], a[href*="ConfidentialityStatement" i], a[rel*="HRMStatementModify" i], a[href*="HRMStatementModify" i]').count();
    h.assert(stale === 0, `The Administration panel still offers ${stale} link(s) to the removed HRM statement page`);
    await admin.close();
  });
}

if (require.main === module) runWorkflow('hrm-retired-statement', workflow, { openPatient: false });
module.exports = { workflow };
