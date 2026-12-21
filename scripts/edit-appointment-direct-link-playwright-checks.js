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
 * Browser regression check for opening an appointment by appointment_no alone.
 *
 * The day sheet appends demographic_no, provider_no, date and time to the edit link, but a
 * link that carries only appointment_no — a bookmark, the receipt window, a support link —
 * does not. editappointment.jsp parsed those absent parameters anyway and answered HTTP 500
 * with a NumberFormatException before rendering (#3729).
 *
 * The strongest assertion available here is equivalence: the bare link and the full
 * day-sheet link address the same appointment, so they must render the same form. Checking
 * only "not 500" would pass on a page that rendered an empty or wrong-patient form.
 *
 * Defaults are for the local devcontainer:
 *   npm run test:edit-appointment-direct-link-playwright
 *
 * Optional environment:
 *   BASE_URL=http://127.0.0.1:8080/carlos
 *   CHROME_PATH=/path/to/chrome-or-chromium
 *   TEST_USER=carlosdoc TEST_PASSWORD=carlos2026 TEST_PIN=2026
 *   APPOINTMENT_NO=1 APPOINTMENT_DEMOGRAPHIC_NO=1
 *   ALLOW_NON_LOCAL_BASE_URL=true only when intentionally targeting a non-local test app
 */


const legacyHarness=require('./lib/legacy-check');
const { chromium } = require('playwright');
const { shouldIgnoreHttpsErrors } = require('./lib/playwright-harness');
const {
  assert,
  buildFailureDetails,
  createRecorder,
  getLaunchOptions,
  gotoApp,
  login,
  validateBaseUrl,
  wirePage,
} = require('./eform-local-playwright-utils');

const config = {
  baseUrl: validateBaseUrl(process.env.BASE_URL || 'http://127.0.0.1:8080/carlos'),
  chromePath: process.env.CHROME_PATH || '',
  testUser: process.env.TEST_USER || 'carlosdoc',
  testPassword: process.env.TEST_PASSWORD || 'carlos2026',
  testPin: process.env.TEST_PIN || '2026',
};
const appointmentNo = process.env.APPOINTMENT_NO || '1';
const demographicNo = process.env.APPOINTMENT_DEMOGRAPHIC_NO || '1';

const failures = [];

// editappointment.jsp stamps a fresh current-time `createdatetime` into the form on every
// response, so two requests that cross a one-second boundary differ even when they rendered
// the same appointment. Comparing raw HTML would make this check intermittently fail for a
// reason that has nothing to do with #3729, so the comparison is over the form's stable
// state: every named field's value, minus the ones the server regenerates per response.
const VOLATILE_FIELDS = new Set(['createdatetime', 'CSRF-TOKEN']);

async function readFormState(page) {
  return page.evaluate((volatile) => {
    const state = [];
    for (const el of document.querySelectorAll('input[name], select[name], textarea[name]')) {
      if (volatile.includes(el.name)) {
        continue;
      }
      const value = el.type === 'checkbox' || el.type === 'radio' ? String(el.checked) : el.value;
      state.push(`${el.name}=${value}`);
    }
    return state.sort().join('\n');
  }, Array.from(VOLATILE_FIELDS));
}

async function fetchEdit(page, query, label, expectedStatus) {
  const search = new URLSearchParams(query).toString();
  const response = await gotoApp(page, config.baseUrl, `/appointment/editappointment?${search}`);
  const status = response ? response.status() : 0;
  if (status !== expectedStatus) {
    failures.push(`${label}: expected HTTP ${expectedStatus}, got ${status}`);
    return null;
  }
  return status === 200 ? readFormState(page) : '';
}

legacyHarness.runLegacyCheck('edit-appointment-direct-link',async({cancellation})=>{
  const recorder = createRecorder();
  const browser = await chromium.launch({...(getLaunchOptions(config.chromePath)),...legacyHarness.NO_PLAYWRIGHT_SIGNAL_HANDLING});
  try {
    const context = await browser.newContext({ ignoreHTTPSErrors: shouldIgnoreHttpsErrors() });
    cancellation?.throwIfCancelled();
    const landingPage = await login(context, config, recorder);
    cancellation?.throwIfCancelled();
    await landingPage.close();
    cancellation?.throwIfCancelled();

    const page = await context.newPage();
    cancellation?.throwIfCancelled();
    wirePage(page, 'edit-appointment', recorder);

    // The #3729 case: only appointment_no, as a bookmark or receipt-window link carries it.
    const bare = await fetchEdit(page, { appointment_no: appointmentNo }, 'bare appointment_no link', 200);
    cancellation?.throwIfCancelled();

    // The day sheet's own link to the same appointment.
    const daySheet = await fetchEdit(page, {
      appointment_no: appointmentNo,
      demographic_no: demographicNo,
      dboperation: 'search',
    }, 'day-sheet link', 200);
    cancellation?.throwIfCancelled();

    if (bare && daySheet && bare !== daySheet) {
      failures.push('bare appointment_no link rendered a different form than the day-sheet link for the same appointment');
    }
    if (bare !== null && !bare.includes(`appointment_no=${appointmentNo}`)) {
      failures.push('bare appointment_no link did not render the edit form for that appointment');
    }

    // A malformed or stale link is a client error, not a server fault.
    await fetchEdit(page, { dboperation: 'search' }, 'no appointment_no', 400);
    cancellation?.throwIfCancelled();
    await fetchEdit(page, { appointment_no: 'abc' }, 'non-numeric appointment_no', 400);
    cancellation?.throwIfCancelled();
    await fetchEdit(page, { appointment_no: ` ${appointmentNo} ` }, 'whitespace-padded appointment_no', 400);
    cancellation?.throwIfCancelled();
    await fetchEdit(page, { appointment_no: '999999999' }, 'unknown appointment_no', 404);
    cancellation?.throwIfCancelled();

    await page.close();
    cancellation?.throwIfCancelled();
    await context.close();
    cancellation?.throwIfCancelled();

    assert(failures.length === 0, `edit appointment link checks failed:\n  - ${failures.join('\n  - ')}`);
    console.log(`PASS appointment ${appointmentNo} opens from a bare link identically to the day-sheet link, and malformed links are 400/404`);
  } catch (error) {
    console.error('FAIL edit appointment direct link Playwright check');
    console.error(error.stack || error.message);
    console.error(JSON.stringify(buildFailureDetails(recorder), null, 2));
    process.exitCode = 1;
  } finally {
    await browser.close();
  }
});
