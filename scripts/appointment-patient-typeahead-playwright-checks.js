#!/usr/bin/env node
/*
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
 * Browser check for the Add/Edit Appointment patient typeahead (issue #3883).
 *
 * Arrowing to a patient and then leaving the field used to fill the name but
 * post demographic_no empty, so the appointment saved with no patient link.
 * src/main/webapp/js/appointmentPatientLink.js now keeps #keyword and
 * #demographic_no/#mrp in step; scripts/appointment-patient-link.test.js pins
 * its rules with fakes. This check proves them on the two real JSPs, against
 * the real SearchDemographic endpoint and the real jQuery UI widget, by reading
 * what each page actually POSTs. On both pages it drives:
 *
 *   1. arrow to a patient, blur, submit: the posted demographic_no (and, on
 *      Edit, the posted MRP) is the highlighted patient's;
 *   2. hand-edit a linked name to other text, submit: demographic_no is
 *      posted empty and the MRP display is cleared;
 *   3. blank a linked name, submit: the link is kept and the linked name is
 *      put back and posted;
 *   4. hand-edit a linked name and submit WITHOUT leaving the field
 *      (requestSubmit while #keyword keeps focus): the page's inline
 *      onsubmit handler (onAdd/onSub) must already see demographic_no
 *      cleared. On Add that is observable in the post too: onAdd's "."
 *      no-show rule turns status into N only for an unlinked name.
 *
 * No appointment is saved. Every POST to appointment/AddRecord and
 * appointment/UpdateRecord is intercepted with page.route(), its form body
 * recorded, and answered with a stub page, so no appointment row is created or
 * changed. The real Add page does create a booking monitor. Its exact browser session,
 * provider/date and pre-existing IDs are captured before opening any Add page;
 * only newly added owned monitors are removed after closing the browser.
 * The pages use the same URLs the day sheet's slot and appointment links open in their popups; the
 * day-sheet navigation itself is appointment-lifecycle's job.
 *
 * No patient name, demographic_no or provider number is printed: failure
 * messages say only whether a value was empty or mismatched (describe()).
 *
 * Demo data only. The default search term matches the devcontainer's FAKE-
 * prefixed demo patients (.devcontainer/db/scripts/demo-name-sanitization.sql);
 * never point this at a database holding real patients.
 *
 * Needs a running Tomcat and the dev database (a manual reference check, like
 * the other *-playwright-checks.js). Defaults are for the local devcontainer:
 *   npm run test:appointment-patient-typeahead-playwright
 *
 * Optional environment:
 *   BASE_URL=http://127.0.0.1:8080/carlos
 *   CHROME_PATH=/path/to/chrome-or-chromium
 *   TEST_USER=carlosdoc TEST_PASSWORD=carlos2026 TEST_PIN=2026
 *   APPOINTMENT_NO=1                 appointment opened in the Edit page
 *   APPOINTMENT_PROVIDER_NO=999998   provider the Add page books for
 *   APPOINTMENT_DAYS_AHEAD=400       date the Add page is opened on
 *   TYPEAHEAD_SEARCH_TERM=FAKE-      typed into #keyword; must return at least
 *                                    one active demo patient
 *   ALLOW_NON_LOCAL_BASE_URL=true only when intentionally targeting a non-local test app
 */

const {
  assert,
  assertNoPageErrors,
  assertNotErrorPage,
  createRecorder,
  createSqlRunner,
  gotoApp,
  launchBrowser,
  login,
  newContext,
  readConfig,
  runCheck,
  wirePage,
  withExpectedDialogs,
} = require('./lib/playwright-harness');
const { appointmentMonitorCleanup } = require('./lib/appointment-page-monitor-cleanup');

const appointmentNo = process.env.APPOINTMENT_NO || '1';
const providerNo = process.env.APPOINTMENT_PROVIDER_NO || '999998';
const daysAhead = Number(process.env.APPOINTMENT_DAYS_AHEAD || '400');
const searchTerm = process.env.TYPEAHEAD_SEARCH_TERM || 'FAKE-';
const HAND_EDITED = 'PW typeahead hand edited';
let bookingDate;

const SAVE_ROUTE = /\/appointment\/(AddRecord|UpdateRecord)$/;

const PAGES = {
  add: {
    label: 'add-appointment',
    saveButton: '#addButton',
    inlineHandler: 'onAdd',
    // Posts only #demographic_no; #mrp has no name on the Add page.
    postsMrpAs: null,
    path() {
      const target = new Date(bookingDate + 'T00:00:00Z');
      const query = new URLSearchParams({
        provider_no: providerNo,
        bFirstDisp: 'true',
        year: String(target.getUTCFullYear()),
        month: String(target.getUTCMonth() + 1),
        day: String(target.getUTCDate()),
        start_time: '10:00',
        end_time: '10:14',
        duration: '15',
      });
      return `/appointment/addappointment?${query.toString()}`;
    },
  },
  edit: {
    label: 'edit-appointment',
    saveButton: '#updateButton',
    inlineHandler: 'onSub',
    postsMrpAs: 'doctorNo',
    path() {
      return `/appointment/editappointment?${new URLSearchParams({ appointment_no: appointmentNo }).toString()}`;
    },
  },
};

/**
 * Describes a field value for a failure message without printing it: patient
 * names, demographic_no and provider numbers never reach the output, even if
 * the check is pointed at a database that is not the FAKE- demo set.
 */
function describe(value) {
  if (value === null || value === undefined) {
    return 'absent';
  }
  return value === '' ? 'empty' : 'non-empty, value withheld';
}

async function openPage(context, recorder, spec, baseUrl) {
  const page = await context.newPage();
  wirePage(page, spec.label, recorder, async (dialog, entry) => {
    recorder.dialogs.push({ ...entry, accepted: true });
    await dialog.accept().catch(() => {});
  });
  const posts = [];
  await page.route((url) => SAVE_ROUTE.test(url.pathname), async (route) => {
    posts.push(new URLSearchParams(route.request().postData() || ''));
    await route.fulfill({
      status: 200,
      contentType: 'text/html; charset=utf-8',
      body: '<!DOCTYPE html><html><body>intercepted by appointment-patient-typeahead check</body></html>',
    });
  });
  await gotoApp(page, baseUrl, spec.path());
  await page.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
  await assertNotErrorPage(page, spec.label);
  assert(await page.locator('#keyword').count() === 1, `${spec.label}: no #keyword field`);
  assert(await page.locator(spec.saveButton).count() === 1, `${spec.label}: no ${spec.saveButton}`);
  return { page, posts };
}

async function fieldState(page) {
  return page.evaluate(() => ({
    keyword: document.getElementById('keyword').value,
    demographicNo: document.getElementById('demographic_no').value,
    mrp: document.getElementById('mrp').value,
  }));
}

/** Types the search term and arrows onto the first result; returns that result. */
async function highlightFirstResult(page, label) {
  const keyword = page.locator('#keyword');
  await keyword.click();
  const response = page.waitForResponse((candidate) => candidate.request().method() === 'POST'
    && new URL(candidate.url()).pathname.endsWith('/demographic/SearchDemographic'), { timeout: 30000 });
  await keyword.fill(searchTerm);
  const items = await (await response).json();
  assert(Array.isArray(items) && items.length > 0,
    `${label}: the search returned no patients; set TYPEAHEAD_SEARCH_TERM to match an active demo patient`);
  await page.locator('ul.ui-autocomplete li.ui-menu-item').first().waitFor({ state: 'visible', timeout: 15000 });
  await page.keyboard.press('ArrowDown');
  const first = items[0];
  const shown = await keyword.inputValue();
  assert(shown === first.formattedName,
    `${label}: arrowing onto the first result did not show that result's name in #keyword`);
  return { value: String(first.value), provider: String(first.provider || ''), name: first.formattedName,
    chartNo: first.chartNo, phone: first.phone, roster: first.rosterStatus };
}

/**
 * Leaves #keyword the way a user does, by clicking another field. The field is Duration, which
 * sits ABOVE the patient name on both pages: the open result menu drops down over the fields
 * below it (on Edit Appointment it covers Notes), and a click there lands on a menu row instead.
 */
async function blurKeyword(page) {
  await page.locator('input[name="duration"]').first().click();
}

/** Links a patient through the widget's own select (arrow + Enter). */
async function linkBySelect(page, label) {
  const item = await highlightFirstResult(page, label);
  await page.keyboard.press('Enter');
  const state = await fieldState(page);
  assert(state.demographicNo === item.value, `${label}: Enter on a highlighted row did not link it`);
  return item;
}

async function save(page, posts, spec) {
  const before = posts.length;
  await page.locator(spec.saveButton).click();
  await page.waitForFunction(() => document.body && /intercepted by appointment-patient-typeahead/.test(document.body.textContent), null, { timeout: 30000 });
  assert(posts.length === before + 1, `${spec.label}: expected exactly one intercepted save POST`);
  return posts[posts.length - 1];
}

async function arrowBlurSubmit(context, recorder, spec, baseUrl) {
  const { page, posts } = await openPage(context, recorder, spec, baseUrl);
  const item = await highlightFirstResult(page, spec.label);
  await blurKeyword(page);
  const state = await fieldState(page);
  assert(state.demographicNo === item.value,
    `${spec.label}: after arrow + blur #demographic_no is not the highlighted patient's (${describe(state.demographicNo)})`);
  assert(state.mrp === item.provider,
    `${spec.label}: after arrow + blur #mrp is not the highlighted patient's MRP (${describe(state.mrp)})`);
  if (spec === PAGES.edit) {
    assert(typeof item.chartNo === 'string', 'Edit search omitted the chart number');
    assert(await page.locator('#chart_no').inputValue() === item.chartNo, 'Edit retained a stale chart number');
    assert(await page.locator('#appointmentPatientPhone').textContent() === item.phone, 'Edit retained a stale phone');
    assert(await page.locator('#appointmentPatientRoster').textContent() === item.roster, 'Edit retained a stale roster');
  }
  const posted = await save(page, posts, spec);
  if (spec === PAGES.edit) {
    assert(posted.get('chart_no') === item.chartNo, 'Edit posted a different chart number from the selection');
  }
  assert(posted.get('demographic_no') === item.value,
    `${spec.label}: the posted demographic_no is not the highlighted patient's (${describe(posted.get('demographic_no'))})`);
  assert(posted.get('keyword') === item.name, `${spec.label}: posted keyword does not match the highlighted patient`);
  if (spec.postsMrpAs) {
    assert(posted.get(spec.postsMrpAs) === item.provider,
      `${spec.label}: the posted ${spec.postsMrpAs} is not the highlighted patient's MRP (${describe(posted.get(spec.postsMrpAs))})`);
  }
  await page.close();
  console.log(`PASS ${spec.label}: arrow + blur commits the highlighted patient and posts its demographic_no`);
}

async function handEditSubmit(context, recorder, spec, baseUrl) {
  const { page, posts } = await openPage(context, recorder, spec, baseUrl);
  await linkBySelect(page, spec.label);
  await page.locator('#keyword').fill(HAND_EDITED);
  if (spec === PAGES.edit) {
    await blurKeyword(page);
    assert(await page.locator('#chart_no').inputValue() === '', 'Unlink retained the chart number');
    assert(await page.locator('#appointmentPatientPhone').textContent() === '', 'Unlink retained the phone');
    assert(await page.locator('#appointmentPatientRoster').textContent() === '', 'Unlink retained the roster');
  }
  const posted = await save(page, posts, spec);
  if (spec === PAGES.edit) assert(posted.get('chart_no') === '', 'Unlink posted a stale chart number');
  assert(posted.get('demographic_no') === '',
    `${spec.label}: a hand-edited name posted a stale demographic_no (${describe(posted.get('demographic_no'))})`);
  assert(posted.get('keyword') === HAND_EDITED, `${spec.label}: the hand-edited name was not posted as typed`);
  if (spec.postsMrpAs) {
    assert(posted.get(spec.postsMrpAs) === '', `${spec.label}: the stale MRP was posted with a hand-edited name`);
  }
  await page.close();
  console.log(`PASS ${spec.label}: a hand-edited name posts demographic_no empty`);
}

async function blankSubmit(context, recorder, spec, baseUrl) {
  const { page, posts } = await openPage(context, recorder, spec, baseUrl);
  const item = await linkBySelect(page, spec.label);
  await page.locator('#keyword').fill('');
  const posted = await save(page, posts, spec);
  assert(posted.get('demographic_no') === item.value,
    `${spec.label}: blanking the name did not keep the link (posted demographic_no ${describe(posted.get('demographic_no'))})`);
  assert(posted.get('keyword') === item.name,
    `${spec.label}: blanking the name did not restore the linked name (posted keyword ${describe(posted.get('keyword'))})`);
  await page.close();
  console.log(`PASS ${spec.label}: a blanked name keeps the link and restores the name`);
}

async function submitWithoutBlur(context, recorder, spec, baseUrl) {
  const { page, posts } = await openPage(context, recorder, spec, baseUrl);
  await linkBySelect(page, spec.label);
  await page.locator('#keyword').fill('.pw no show');
  // Record what the page's own inline onsubmit handler reads. The attribute
  // calls the global by name at submit time, so wrapping it is enough.
  await page.evaluate((name) => {
    const original = window[name];
    window[name] = function recordingHandler(...args) {
      window.pwInlineSawDemographicNo = document.getElementById('demographic_no').value;
      return original.apply(this, args);
    };
  }, spec.inlineHandler);
  const focused = await page.evaluate(() => document.activeElement && document.activeElement.id);
  assert(focused === 'keyword', `${spec.label}: #keyword must still have focus, so no blur can settle the link first`);
  const before = posts.length;
  await page.evaluate((selector) => {
    const form = document.getElementById('keyword').form;
    form.requestSubmit(document.querySelector(selector));
  }, spec.saveButton);
  await page.waitForFunction(() => document.body && /intercepted by appointment-patient-typeahead/.test(document.body.textContent), null, { timeout: 30000 });
  assert(posts.length === before + 1, `${spec.label}: expected exactly one intercepted save POST`);
  const posted = posts[posts.length - 1];
  assert(posted.get('demographic_no') === '',
    `${spec.label}: a submit without blur posted a stale demographic_no (${describe(posted.get('demographic_no'))})`);
  if (spec === PAGES.add) {
    // onAdd sets status N for a "." name only when demographic_no is already
    // empty, so this is the inline handler's view of the link, as posted.
    assert(posted.get('status') === 'N',
      `${spec.label}: onAdd ran before the link was reconciled (status=${posted.get('status')}, expected N)`);
  }
  await page.close();
  console.log(`PASS ${spec.label}: the inline ${spec.inlineHandler}() sees the reconciled link on a submit without blur`);
}

async function searchHandoffs(context, recorder, spec, baseUrl) {
  for (const [typed, mode, expected] of [
    ['1980', 'search_dob', '1980'], [' 1980-01 ', 'search_dob', '1980-01'], ['1980/01', 'search_dob', '1980-01'],
    ['1980-%-01', 'search_dob', '1980-%-01'], ['19800101', 'search_dob', '1980-01-01'],
    ['%b6100541234567890', 'search_hin', '1234567890'],
  ]) {
    const { page, posts } = await openPage(context, recorder, spec, baseUrl);
    let termLogged = false;
    page.on('console', message => { if (message.text() === typed) termLogged = true; });
    await page.locator('#keyword').fill(typed);
    await Promise.all([
      page.waitForNavigation({ waitUntil: 'domcontentloaded', timeout: 30000 }),
      page.locator('#searchBtn').click(),
    ]);
    await assertNotErrorPage(page, spec.label);
    assert(posts.length === 0, `${spec.label}: searching unexpectedly saved an appointment`);
    assert(await page.locator('form[name="titlesearch"] select[name="search_mode"]').inputValue() === mode,
      `${spec.label}: the picker received the wrong search mode`);
    assert(await page.locator('form[name="titlesearch"] input[name="keyword"]').inputValue() === expected,
      `${spec.label}: the picker received the wrong search keyword`);
    assert(!termLogged, `${spec.label}: a search term reached the browser console`);
    await page.close();
  }
  for (const malformed of ['1980-13', '19801301', '1980--01', '%']) {
    const { page, posts } = await openPage(context, recorder, spec, baseUrl);
    let handoffs = 0;
    page.on('request', request => {
      if (new URL(request.url()).pathname.endsWith('/demographic/DemographicSearchChoosePatient')) handoffs += 1;
    });
    const beforeUrl = page.url();
    await page.locator('#keyword').fill(malformed);
    const dialogs = await withExpectedDialogs(page, () => page.locator('#searchBtn').click());
    assert(dialogs.length === 1 && dialogs[0].type === 'alert' && dialogs[0].text.length > 10,
      `${spec.label}: malformed DOB did not show one validation alert`);
    assert(handoffs === 0 && posts.length === 0 && page.url() === beforeUrl,
      `${spec.label}: malformed DOB submitted or navigated`);
    assert(await page.locator('#keyword').inputValue() === malformed,
      `${spec.label}: malformed DOB was silently changed`);
    await page.close();
  }
  console.log(`PASS ${spec.label}: partial/wildcard DOB and card swipes reach the picker without leaking terms`);
}

async function main() {
  assert(/^\d+$/.test(appointmentNo), 'APPOINTMENT_NO must be numeric');
  assert(/^\d+$/.test(providerNo), 'APPOINTMENT_PROVIDER_NO must be numeric');
  assert(Number.isInteger(daysAhead) && daysAhead > 0 && daysAhead < 3650,
    'APPOINTMENT_DAYS_AHEAD must be a day count between 1 and 3649');
  assert(searchTerm.length >= 2, 'TYPEAHEAD_SEARCH_TERM must be at least 2 characters (the widget minLength)');

  const config = readConfig();
  const recorder = createRecorder();
  // Hold one date across all pages, including a run spanning UTC midnight.
  bookingDate = new Date(Date.now() + daysAhead * 24 * 60 * 60 * 1000).toISOString().slice(0, 10);
  const sql = createSqlRunner(config.mysql);
  const monitors = appointmentMonitorCleanup({ sql: statement => sql.rows(statement).map(row => row.join('\t')).join('\n'), provider: providerNo,
    date: bookingDate, baseUrl: config.baseUrl });
  const failures = [];
  let browser;
  try {
    browser = await launchBrowser(config);
    const context = await newContext(browser, config);
    const landing = await login(context, config, recorder);
    await landing.close();
    await monitors.remember(context);
    for (const spec of [PAGES.add, PAGES.edit]) {
      await arrowBlurSubmit(context, recorder, spec, config.baseUrl);
      await handEditSubmit(context, recorder, spec, config.baseUrl);
      await blankSubmit(context, recorder, spec, config.baseUrl);
      await submitWithoutBlur(context, recorder, spec, config.baseUrl);
      await searchHandoffs(context, recorder, spec, config.baseUrl);
    }
    assertNoPageErrors(recorder, [PAGES.add.label, PAGES.edit.label]);
  } catch (error) {
    failures.push(error);
  } finally {
    try { if (browser) await browser.close(); } catch (error) { failures.push(error); }
    try { monitors.cleanup(); } catch (error) { failures.push(error); }
    try { sql.dispose(); } catch (error) { failures.push(error); }
  }
  if (failures.length === 1) throw failures[0];
  if (failures.length > 1) throw new AggregateError(failures, 'Appointment typeahead validation and fixture cleanup failed');
}

if (require.main === module) {
  runCheck({ name: 'appointment-patient-typeahead', run: main });
}

module.exports = {
  PAGES, SAVE_ROUTE, describe, main,
};
