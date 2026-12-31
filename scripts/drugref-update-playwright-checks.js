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
 * Browser regression check for Administration > Update Drugref, driven the way
 * an operator uses it: log in, open the Administration panel, click the
 * "Update Drugref" link, read the status panel, and (optionally) click the
 * button and follow the run to its end.
 *
 * Why this exists. A tester on 2026.08.0-alpha11 reported that "the feature to
 * trigger drugref to update the db from CARLOS is not working". What actually
 * happened: the click DID reach DrugRef, which dropped every drug table, then
 * died on a Hibernate 7 HQL rejection with its in-progress flag still set. The
 * page said "Update has started" and never looked again, the status probe said
 * "updating" forever, and drug search answered "None found" until the seed was
 * reloaded by hand. Nothing in the suite drove this page. This check pins:
 *
 *   1. The page reaches DrugRef: the verify probe answers a real date/version.
 *   2. The status relay (method=status) answers JSON with a `state`, so the
 *      page can tell "running" from "died". UNAVAILABLE is accepted only when
 *      DRUGREF_UPDATE_REQUIRE_STATUS is not "true" (a DrugRef build older than
 *      getUpdateStatus); the packaged deployment must answer a real state.
 *      An intercepted FAILED status also proves the actual page displays a
 *      rollback failure without claiming the previous dataset was preserved.
 *   3. With DRUGREF_UPDATE_TRIGGER=true: the click gets "running" (or "already
 *      running"), the page follows the run, the run ends SUCCEEDED, the date in
 *      the panel moves forward, and a live drug search still answers. This
 *      rebuilds the DrugRef database from DPD_BASE_URL and takes 15-60 minutes
 *      against Health Canada; point DPD_BASE_URL at a local mirror in CI.
 *
 * Patient Search selects one active chart with Rx access for both searches.
 * Without one, a read-only run reports SKIP (exit 2) after checking status.
 * A triggered run fails before rebuilding if it cannot establish a baseline.
 *
 * Runs read-only by default (steps 1 and 2 only), so it is safe in the
 * deb-install suite loop (docs/ui-tests/deb-install-validation.md §6).
 *
 * Requires the deb-install env contract: BASE_URL, TEST_USER, TEST_PASSWORD, TEST_PIN.
 * On a freshly installed deb the packaged admin credential is flagged for a forced password
 * reset, so also set RESET_PASSWORD to a new password meeting the policy; the check completes
 * that reset once and then logs in with it.
 * Optional: DRUGREF_UPDATE_TRIGGER (default false), DRUGREF_UPDATE_TIMEOUT_SEC
 *   (default 3600), DRUGREF_UPDATE_REQUIRE_STATUS (default false), CHROME_PATH,
 *   DRUGREF_DEMOGRAPHIC_NO (override automatic chart selection, or "none" for an empty install),
 *   DRUGREF_MISSING_DEMOGRAPHIC_NO (optional absent ID to test before the valid chart),
 *   DRUGREF_UPDATE_SCREENSHOT_DIR (default /tmp), DRUG_SEARCH_TERM (default "amox").
 */


const legacyHarness=require('./lib/legacy-check');
const { chromium } = require('playwright');
const { shouldIgnoreHttpsErrors, SkipCheck } = require('./lib/playwright-harness');
const {
  assert,
  assertNoPageErrors,
  assertNotErrorPage,
  buildFailureDetails,
  createRecorder,
  getLaunchOptions,
  gotoApp,
  login,
  screenshot,
  validateBaseUrl,
  wirePage,
} = require('./eform-local-playwright-utils');

const config = {
  baseUrl: validateBaseUrl(process.env.BASE_URL || 'http://127.0.0.1:8080/carlos'),
  chromePath: process.env.CHROME_PATH || '',
  testUser: process.env.TEST_USER || 'carlosdoc',
  testPassword: process.env.TEST_PASSWORD || 'carlos2026',
  testPin: process.env.TEST_PIN || '2026',
  // Only needed against a freshly installed deb, whose generated admin credential is flagged
  // for a forced password reset; login() completes the reset once and carries on.
  resetPassword: process.env.RESET_PASSWORD || '',
  screenshotDir: process.env.DRUGREF_UPDATE_SCREENSHOT_DIR || '/tmp',
};
const trigger = process.env.DRUGREF_UPDATE_TRIGGER === 'true';
// The trigger REBUILDS the target's drug database, so it is refused against anything but a
// loopback target. DRUGREF_UPDATE_TRIGGER=true alone is an easy thing to leave exported in
// a shell that is later pointed at a real installation with ALLOW_NON_LOCAL_BASE_URL.
if (trigger) {
  const host = config.baseUrl.hostname.replace(/^\[|\]$/g, '').toLowerCase();
  assert(
    new Set(['localhost', '127.0.0.1', '::1', '0:0:0:0:0:0:0:1']).has(host),
    `DRUGREF_UPDATE_TRIGGER=true rebuilds the DrugRef database and is refused against the `
      + `non-loopback target ${host}. Run it against a disposable local install.`,
  );
}
const chart = process.env.DRUGREF_DEMOGRAPHIC_NO;
const missingChart = process.env.DRUGREF_MISSING_DEMOGRAPHIC_NO ?? (chart === 'none' ? '1' : '');
const validId = (id) => /^[1-9]\d*$/.test(id) && Number(id) <= 2147483647;
assert(chart === undefined || validId(chart) || (chart === 'none' && !trigger),
  'DRUGREF_DEMOGRAPHIC_NO must be a positive chart number (or "none" for read-only checks)');
assert((!missingChart && chart !== 'none') || (validId(missingChart) && missingChart !== chart),
  'DRUGREF_MISSING_DEMOGRAPHIC_NO must name a different, absent chart');
const requireStatus = process.env.DRUGREF_UPDATE_REQUIRE_STATUS === 'true';
const timeoutSec = Number(process.env.DRUGREF_UPDATE_TIMEOUT_SEC || '3600');
const searchTerm = process.env.DRUG_SEARCH_TERM || 'amox';
assert(Number.isInteger(timeoutSec) && timeoutSec > 0 && timeoutSec <= 86400, `DRUGREF_UPDATE_TIMEOUT_SEC must be an integer from 1 to 86400, got ${process.env.DRUGREF_UPDATE_TIMEOUT_SEC}`);

// Context-relative: BASE_URL carries the webapp context (/carlos), and the page's own
// calls are made against it.
const ENDPOINT = `${config.baseUrl.pathname.replace(/\/$/, '')}/rx/updateDrugrefDB`;

function postedMethod(response) {
  const body = response.request().postData() || '';
  const match = /(?:^|&)method=([^&]*)/.exec(body);
  return match ? decodeURIComponent(match[1]) : '';
}

async function checkMissingChart(context, recorder) {
  const page = await context.newPage();
  wirePage(page, 'rx-unavailable', recorder);
  try {
    const response = await gotoApp(page, config.baseUrl, `/rx/choosePatient?demographicNo=${missingChart}`);
    assert(response?.ok(), `Absent chart returned HTTP ${response?.status()}`);
    const link = page.locator('#rx-patient-unavailable a');
    assert(await link.isVisible(), 'Missing Patient Search link for unavailable chart');
    assert(await page.locator('form, #searchString, #searchDrug3Wrapper').count() === 0,
      'Prescribing controls rendered for an unavailable chart');
    await link.click();
    await page.locator('form[name="titlesearch"] input#keyword[name="keyword"]').waitFor({ state: 'visible', timeout: 30000 });
    await assertNotErrorPage(page, 'Return to Patient Search');
  } finally {
    await page.close();
  }
}

// A blank active search shows recent charts only. A comma supplies empty last
// and first name prefixes and searches the active list, including on first login.
// Let Patient Search exclude merged and inaccessible records for this session.
async function prescribingPatient(page, baseUrl) {
  const response = await gotoApp(page, baseUrl, '/demographic/DemographicSearch?search_mode=search_name'
    + '&keyword=%2C&ptstatus=active&displaymode=Search&orderby=demographic_no&limit1=0&limit2=10&dboperation=search_titlename');
  assert(response?.ok(), `Patient Search returned HTTP ${response?.status()}`);
  await assertNotErrorPage(page, 'Patient Search');
  const results = page.locator('#patientResults');
  assert(await results.isVisible(), 'Patient Search results table is missing');
  if (!await results.locator('td.demoIdSearch').count()) return null;
  // During package upgrades Patient Search on beta10 still renders Rx as a link.
  const row = results.locator('tr:has(button.rxBtn, a.rxBtn)').first();
  assert(await row.count(), 'Patient Search returned charts without prescribing access');
  const id = (await row.locator('td.demoIdSearch').innerText()).trim();
  assert(/^[1-9]\d*$/.test(id), 'Patient Search returned an invalid demographic number');
  return id;
}

/**
 * Searches for a drug through the prescribing UI, the way a clinician does, and returns the
 * number of matches. Deliberately not an XML-RPC call: what matters is that a prescriber can
 * find a drug, which exercises the search index, the Rx page and the relay together.
 */
async function searchDrugs(context, config, recorder, demographicNo, term, label) {
  const rxPage = await context.newPage();
  wirePage(rxPage, label, recorder);
  try {
    const picker = await gotoApp(rxPage, config.baseUrl, `/rx/choosePatient?demographicNo=${demographicNo}`);
    assert(picker?.ok(), `${label}: Rx picker returned HTTP ${picker?.status()}`);
    assert(!await rxPage.locator('#rx-patient-unavailable').isVisible(),
      'Synthetic chart unavailable. Set DRUGREF_DEMOGRAPHIC_NO to an existing synthetic chart or "none" on an empty install.');
    await rxPage.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
    const searchBox = rxPage.locator('#searchString');
    await searchBox.waitFor({ state: 'visible', timeout: 20000 });
    const [searchResponse] = await Promise.all([
      rxPage.waitForResponse((r) => r.url().includes('/rx/searchDrug') && r.request().method() === 'POST', { timeout: 60000 }),
      searchBox.pressSequentially(term, { delay: 120 }),
    ]);
    assert(searchResponse.ok(), `${label}: search returned HTTP ${searchResponse.status()}`);
    const payload = await searchResponse.json();
    return Array.isArray(payload.results) ? payload.results.length : 0;
  } finally {
    await rxPage.close();
  }
}

async function callStatus(page) {
  // Same call the page makes, through the page's own session and CSRF token.
  return page.evaluate(async (endpoint) => {
    const token = (document.querySelector('input[name="CSRF-TOKEN"]') || {}).value || '';
    const body = new URLSearchParams();
    body.append('method', 'status');
    body.append('CSRF-TOKEN', token);
    const r = await fetch(endpoint, {
      method: 'POST',
      credentials: 'same-origin',
      headers: {
        'Content-Type': 'application/x-www-form-urlencoded',
        'CSRF-TOKEN': token,
        'X-Requested-With': 'XMLHttpRequest',
      },
      body: body.toString(),
    });
    return { status: r.status, contentType: r.headers.get('content-type') || '', text: await r.text() };
  }, ENDPOINT);
}

async function checkRollbackFailureDisplay(context, recorder) {
  const page = await context.newPage();
  wirePage(page, 'drugref-rollback-failure-display', recorder);
  const message = 'failed during importing DPD data -- AND the previous dataset could NOT be restored: '
    + 'SQLException: recovery unavailable; reload the drug reference seed';
  let interceptedStatus = 0;
  let attemptedUpdates = 0;
  try {
    // Intercept only this page's exact relay. Verify remains a live read, and
    // the mutation is blocked even if a future page regression tries to start it.
    await page.route(
      (url) => url.origin === config.baseUrl.origin && url.pathname === ENDPOINT,
      async (route) => {
        const method = new URLSearchParams(route.request().postData() || '').get('method');
        if (method === 'updateDB') {
          attemptedUpdates += 1;
          await route.abort('blockedbyclient');
        } else if (method === 'status') {
          interceptedStatus += 1;
          await route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify({
              state: 'FAILED', step: 'importing DPD data', message,
              startedAt: '', finishedAt: '', lastUpdate: '',
            }),
          });
        } else {
          await route.continue();
        }
      },
    );
    await gotoApp(page, config.baseUrl, '/admin/ViewUpdateDrugref');
    await assertNotErrorPage(page, 'DrugRef rollback failure page');
    await page.waitForFunction(
      (expected) => document.getElementById('updateResult')?.textContent.includes(expected),
      message,
      { timeout: 20000 },
    );
    const result = page.locator('#updateResult');
    assert(await result.isVisible(), 'rollback failure result is hidden');
    const text = await result.innerText();
    assert(text.includes('FAILED') && text.includes(message), `rollback failure details missing: ${text}`);
    assert(!/previous drug data was kept|previous dataset was preserved/i.test(text),
      `rollback failure falsely claims preservation: ${text}`);
    assert(/\balert-danger\b/.test(await result.getAttribute('class')), 'rollback failure is not marked as an error');
    assert(interceptedStatus > 0, 'the real page did not request the intercepted status');
    assert(attemptedUpdates === 0, 'rendering a failure unexpectedly attempted a database rebuild');
    console.log('STEP 2b rollback failure display: PASS (details retained; no false preservation claim; no rebuild)');
  } finally {
    await page.close();
  }
}

async function checkUncertainUpdateResponse(context) {
  for (const failure of ['transport', 'null-result']) {
    const page = await context.newPage();
    let state = 'SUCCEEDED'; // Intentionally stale: must not confirm this request.
    let attempts = 0;
    try {
      await page.route(
        url => url.origin === config.baseUrl.origin && url.pathname === ENDPOINT,
        async route => {
          const method = new URLSearchParams(route.request().postData() || '').get('method');
          if (method === 'updateDB') {
            attempts++;
            if (failure === 'transport') return route.abort('connectionreset');
            return route.fulfill({ status: 200, contentType: 'application/json', body: '{"result":null}' });
          }
          const reply = method === 'status' ? { state } : {
            lastUpdate: state === 'RUNNING' ? 'updating' : '2026-09-10',
            version: 'test-fixture', drugDatabase: 'DPD',
          };
          return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(reply) });
        },
      );
      await gotoApp(page, config.baseUrl, '/admin/ViewUpdateDrugref');
      await page.locator('#updatedb').waitFor({ state: 'visible', timeout: 20000 });
      await page.locator('#updatedb').click();
      await page.waitForFunction(() => window.updateRequestUncertain === true);
      await page.evaluate(async () => {
        clearTimeout(pollTimer);
        updateDB(); // Direct invocation must not bypass the uncertain lock.
        startUpdate();
        await pollStatus();
      });
      assert(attempts === 1, 'uncertain DrugRef request permitted a duplicate trigger');
      assert(!(await page.locator('#updatedb').isVisible()), 'stale success re-enabled the uncertain trigger');
      state = 'RUNNING';
      await page.evaluate(() => pollStatus());
      assert(!(await page.locator('#updatedb').isVisible()), 'running rebuild re-enabled the trigger');
      state = 'FAILED';
      await page.evaluate(() => pollStatus());
      assert(await page.locator('#updatedb').isVisible(), 'confirmed terminal outcome did not restore the trigger');
      assert(attempts === 1, 'status reconciliation unexpectedly started another rebuild');
      console.log(`STEP 2c uncertain ${failure}: PASS (one intercepted POST, status-confirmed recovery)`);
    } finally {
      await page.close();
    }
  }
}

legacyHarness.runLegacyCheck('drugref-update',async({cancellation})=>{
  let phase = 'login';
  const recorder = createRecorder();
  const browser = await chromium.launch({...(getLaunchOptions(config.chromePath)),...legacyHarness.NO_PLAYWRIGHT_SIGNAL_HANDLING});
  try {
    // Certificate validation is bypassed for loopback only. BASE_URL can be pointed at a
    // remote deployment with ALLOW_NON_LOCAL_BASE_URL=true, and this check logs in as an
    // administrator and carries CSRF tokens, so an unvalidated certificate there would be
    // a real exposure rather than the self-signed localhost cert the runbook expects.
    const loopback = new Set(['localhost', '127.0.0.1', '::1', '0:0:0:0:0:0:0:1']);
    const isLoopback = loopback.has(config.baseUrl.hostname.replace(/^\[|\]$/g, '').toLowerCase());
    const context = await browser.newContext({ ignoreHTTPSErrors: shouldIgnoreHttpsErrors(config.baseUrl), viewport: { width: 1280, height: 900 } });
    cancellation?.throwIfCancelled();
    const landing = await login(context, config, recorder);
    cancellation?.throwIfCancelled();
    await landing.close();
    cancellation?.throwIfCancelled();

    phase = 'administration and verification';
    // Reach the page the way an operator does: the Administration panel's link
    // opens it in a popup window.
    const admin = await context.newPage();
    cancellation?.throwIfCancelled();
    wirePage(admin, 'admin-panel', recorder);
    await gotoApp(admin, config.baseUrl, '/admin/ViewAdmin');
    cancellation?.throwIfCancelled();
    await admin.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
    cancellation?.throwIfCancelled();
    await assertNotErrorPage(admin, 'administration panel');
    cancellation?.throwIfCancelled();
    const link = admin.locator('a', { hasText: /^\s*Update Drugref\s*$/i }).first();
    await link.waitFor({ state: 'attached', timeout: 20000 });
    cancellation?.throwIfCancelled();
    // Registered BEFORE the click: the popup fetches its CSRF token and fires the verify
    // probe from its own DOMContentLoaded, which can complete before a waiter attached to
    // the popup afterwards exists — a 30s timeout on a page that worked.
    const verifyResponsePromise = context.waitForEvent('response', {
      predicate: (r) => r.url().includes(ENDPOINT) && postedMethod(r) === 'verify',
      timeout: 30000,
    });
    // Keep the original promise for the assertion below, while observing a
    // teardown rejection if an earlier navigation/readiness assertion fails.
    verifyResponsePromise.catch(() => {});
    const [popup] = await Promise.all([
      context.waitForEvent('page', { timeout: 20000 }),
      link.evaluate((a) => a.click()),
    ]);
    cancellation?.throwIfCancelled();
    wirePage(popup, 'update-drugref', recorder);
    await popup.waitForLoadState('domcontentloaded', { timeout: 30000 });
    cancellation?.throwIfCancelled();
    // A new popup's initial about:blank document can finish before its real
    // navigation. Require the actual page's DOM before inspecting its body.
    await popup.locator('#dbInfo').waitFor({ state: 'attached', timeout: 30000 });
    cancellation?.throwIfCancelled();
    await assertNotErrorPage(popup, 'Update Drugref page');
    cancellation?.throwIfCancelled();
    const popupUrl = new URL(popup.url());
    assert(popupUrl.origin === config.baseUrl.origin
      && popupUrl.pathname === config.baseUrl.pathname.replace(/\/$/, '') + '/admin/ViewUpdateDrugref',
    'administration link opened an unexpected origin or path');

    // Step 1: the verify probe answered and the panel shows a real dataset.
    const verifyResponse = await verifyResponsePromise;
    cancellation?.throwIfCancelled();
    assert(verifyResponse.status() === 200, `verify probe answered HTTP ${verifyResponse.status()}`);
    const verify = await verifyResponse.json();
    cancellation?.throwIfCancelled();
    assert(
      verify && verify.lastUpdate && verify.lastUpdate !== 'updating',
      `verify answered ${JSON.stringify(verify)}: DrugRef is unavailable, has no data, or an update is already running`,
    );
    await popup.locator('#statusDisplay').waitFor({ state: 'visible', timeout: 20000 });
    cancellation?.throwIfCancelled();
    const dateBefore = (await popup.locator('#dbDateTime').innerText()).trim();
    cancellation?.throwIfCancelled();
    assert(dateBefore === verify.lastUpdate, `panel shows "${dateBefore}" but verify said "${verify.lastUpdate}"`);
    assert((await popup.locator('#drugDatabase').innerText()).trim().length > 0, 'panel shows no database name');
    cancellation?.throwIfCancelled();
    console.log(`STEP 1 verify: PASS (${verify.drugDatabase} ${verify.version}, last update ${dateBefore})`);

    phase = 'pre-update prescribing';
    // Step 1b: drug search works BEFORE the update. Without this the post-update search below
    // cannot distinguish "the rebuild broke prescribing" from "prescribing was already broken",
    // which is the whole question an operator is asking when they press the button.
    // The Rx picker has minLength: 3 (SearchDrug3.jsp), so a shorter term emits no POST at all
    // and searchDrugs would sit out its 60s timeout instead of saying why.
    if (missingChart) {
      await checkMissingChart(context, recorder);
      cancellation?.throwIfCancelled();
      console.log('STEP 1b unavailable chart: PASS (returned to Patient Search)');
    }
    const demographicNo = chart === 'none' ? null : chart ?? await prescribingPatient(admin, config.baseUrl);
    cancellation?.throwIfCancelled();
    let foundBefore;
    const missingFixture = 'no active patient fixture for prescribing';
    if (!demographicNo) {
      assert(!trigger, `${missingFixture}; refusing to rebuild without a baseline search`);
      console.log(`STEP 1b search (before): SKIP (${missingFixture})`);
    } else {
      assert(searchTerm.length >= 3, `DRUG_SEARCH_TERM must be at least 3 characters, got "${searchTerm}"`);
      foundBefore = await searchDrugs(context, config, recorder, demographicNo, searchTerm, 'drug-search-before');
      cancellation?.throwIfCancelled();
      assert(foundBefore > 0, `drug search for "${searchTerm}" found nothing BEFORE any update: the installed dataset is already unusable`);
      console.log(`STEP 1b search (before): PASS ("${searchTerm}" -> ${foundBefore} result(s))`);
    }

    phase = 'status and recovery display';
    // Step 2: the status relay answers JSON with a state the page can act on.
    const statusReply = await callStatus(popup);
    cancellation?.throwIfCancelled();
    assert(statusReply.status === 200, `status relay answered HTTP ${statusReply.status}`);
    assert(/json/i.test(statusReply.contentType), `status relay answered "${statusReply.contentType}", not JSON`);
    let status;
    try {
      status = JSON.parse(statusReply.text);
    } catch (e) {
      assert(false, `status relay body is not JSON: ${statusReply.text.slice(0, 200)}`);
    }
    assert(typeof status.state === 'string' && status.state.length > 0, `status has no state: ${statusReply.text}`);
    if (status.state === 'UNAVAILABLE') {
      assert(!requireStatus, 'status relay answered UNAVAILABLE: DrugRef is down or predates getUpdateStatus');
      console.log('STEP 2 status: PASS with UNAVAILABLE (DrugRef build without getUpdateStatus; set DRUGREF_UPDATE_REQUIRE_STATUS=true to reject)');
    } else {
      assert(['IDLE', 'RUNNING', 'SUCCEEDED', 'FAILED'].includes(status.state), `unexpected state ${status.state}`);
      assert(status.state !== 'RUNNING', 'an update is already running; rerun when it has finished');
      console.log(`STEP 2 status: PASS (state ${status.state}${status.message ? ', ' + status.message : ''})`);
    }
    // Load-bearing: #updateButton now renders hidden and is only revealed once a probe
    // reports a definite state, so this asserts the page positively enabled the trigger
    // rather than merely never having hidden it.
    assert(await popup.locator('#updatedb').isVisible(), 'the Update Drugref button is not visible');
    cancellation?.throwIfCancelled();

    await checkRollbackFailureDisplay(context, recorder);
    cancellation?.throwIfCancelled();
    await checkUncertainUpdateResponse(context);
    cancellation?.throwIfCancelled();

    if (!trigger) {
      await screenshot(popup, config.screenshotDir, 'drugref-update-page');
    cancellation?.throwIfCancelled();
      console.log('STEP 3 trigger: SKIPPED (set DRUGREF_UPDATE_TRIGGER=true to rebuild the DrugRef database)');
    } else {
      phase = 'update';
      // Step 3: click, and follow the run to its end.
      const [startResponse] = await Promise.all([
        popup.waitForResponse((r) => r.url().includes(ENDPOINT) && postedMethod(r) === 'updateDB', { timeout: 60000 }),
        popup.locator('#updatedb').click(),
      ]);
      assert(startResponse.status() === 200, `updateDB answered HTTP ${startResponse.status()}`);
      const start = await startResponse.json();
      assert(
        start.result === 'running' || start.result === 'updating',
        `updateDB answered ${JSON.stringify(start)}: the trigger did not reach DrugRef`,
      );
      await popup.locator('#updateResult').waitFor({ state: 'visible', timeout: 20000 });
      const startText = (await popup.locator('#updateResult').innerText()).trim();
      assert(/started|already running/i.test(startText), `page reported "${startText}" after the click`);
      console.log(`STEP 3a trigger: PASS (${start.result}: "${startText.slice(0, 80)}")`);

      const deadline = Date.now() + timeoutSec * 1000;
      let last = null;
      let sawRunning = false;
      while (Date.now() < deadline) {
        const reply = await callStatus(popup);
        assert(reply.status === 200, `status relay answered HTTP ${reply.status} mid-run`);
        last = JSON.parse(reply.text);
        if (last.state === 'RUNNING') {
          sawRunning = true;
        } else if (last.state === 'UNAVAILABLE') {
          // Older DrugRef: only the verify probe knows. Poll it instead.
          const v = await popup.evaluate(async (endpoint) => {
            const token = (document.querySelector('input[name="CSRF-TOKEN"]') || {}).value || '';
            const body = new URLSearchParams();
            body.append('method', 'verify');
            body.append('CSRF-TOKEN', token);
            const r = await fetch(endpoint, {
              method: 'POST',
              credentials: 'same-origin',
              headers: { 'Content-Type': 'application/x-www-form-urlencoded', 'CSRF-TOKEN': token, 'X-Requested-With': 'XMLHttpRequest' },
              body: body.toString(),
            });
            return r.json();
          }, ENDPOINT);
          if (v.lastUpdate !== 'updating') {
            break;
          }
          sawRunning = true;
        } else {
          break;
        }
        await popup.waitForTimeout(15000);
      }
      assert(last && last.state !== 'RUNNING', `update still running after ${timeoutSec}s: ${JSON.stringify(last)}`);
      assert(last.state !== 'FAILED', `update FAILED: ${last.message}`);
      console.log(`STEP 3b run: PASS (${sawRunning ? 'observed RUNNING, then ' : ''}${last.state}${last.message ? ': ' + last.message : ''})`);

      cancellation?.throwIfCancelled();
      // The page must have followed the run and now show the new date.
      await popup.waitForFunction(
        (before) => {
          const el = document.getElementById('dbDateTime');
          return el && el.textContent.trim() && el.textContent.trim() !== before;
        },
        dateBefore,
        { timeout: 60000 },
      );
    cancellation?.throwIfCancelled();
      const dateAfter = (await popup.locator('#dbDateTime').innerText()).trim();
    cancellation?.throwIfCancelled();
      assert(dateAfter > dateBefore, `last-update date did not move forward: "${dateBefore}" -> "${dateAfter}"`);
      const resultText = (await popup.locator('#updateResult').innerText()).trim();
    cancellation?.throwIfCancelled();
      assert(/completed/i.test(resultText), `page reports "${resultText}" after the run ended`);
      console.log(`STEP 3c page: PASS (panel now shows ${dateAfter}; "${resultText.slice(0, 100)}")`);

      // And prescribing still finds drugs in the REBUILT dataset. This is the one that
      // matters: the original defect left the drug tables empty, so search answered nothing
      // and the page reported success anyway.
      phase = 'post-update prescribing';
      const foundAfter = await searchDrugs(context, config, recorder, demographicNo, searchTerm, 'drug-search-after');
    cancellation?.throwIfCancelled();
      assert(foundAfter > 0, `drug search for "${searchTerm}" found ${foundBefore} result(s) before the update and NOTHING after it: the rebuild destroyed the dataset`);
      console.log(`STEP 3d search (after): PASS ("${searchTerm}" -> ${foundAfter} result(s), was ${foundBefore} before)`);
      await screenshot(popup, config.screenshotDir, 'drugref-update-done');
    cancellation?.throwIfCancelled();
    }

    await popup.close();
    cancellation?.throwIfCancelled();
    await admin.close();
    cancellation?.throwIfCancelled();
    assertNoPageErrors(recorder);
    await context.close();
    cancellation?.throwIfCancelled();
    if (!demographicNo) throw new SkipCheck(missingFixture);
    console.log('PASS drugref update page');
  } catch (error) {
    if (error instanceof SkipCheck) throw error;
    console.error(`FAIL drugref update Playwright check: ${phase}`);
    console.error(error.stack || error.message);
    console.error(JSON.stringify(buildFailureDetails(recorder), null, 2));
    throw new Error(`${phase}: ${error.message}`, { cause: error });
  } finally {
    await browser.close();
  }
},{cancellationGraceMs:(timeoutSec+120)*1000});
