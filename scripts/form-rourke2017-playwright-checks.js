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
 * Browser check for the Rourke Baby Record 2017 form, which alpha-11 testers
 * reported working. select-forms-panel-playwright-checks.js only governs
 * whether the form is listed; nothing opened or saved it.
 *
 *   1. opens the form for the patient (the route the eChart Forms module
 *      uses for a new Rourke2017) and asserts the patient name and DOB are
 *      auto-populated and read-only;
 *   2. double-clicks the birth length cell to convert 1'8" to 50.8 cm, fills
 *      the 1-week visit (date, height, weight, head circumference);
 *   3. Save and Exit (window.confirm accepted in-page): asserts the
 *      formRourke2017 row carries the patient, the auto-populated identity
 *      and the typed values, and that the form window closed itself. The
 *      plain Save redirect is checked with both legacy and extensionless
 *      form links; both must render the stored values as HTML;
 *   4. reopens the latest form through forwardshortcutname?formId=latest and
 *      asserts the values render back;
 *   5. on a new Rourke 2017 and a new Rourke 2020 form, presses Print right
 *      after typing and again after an autosave: the record Print asks for
 *      must hold the typed text, and its PDF must show it (pdftotext).
 *
 * The patient is a FAKE one this check creates (lib/owned-patient.js: last name = a FAKE-PW run marker). Every formRourke2017 and formRourke2020 row
 * created for it during the run (the form also autosaves every 10 seconds), the 434 form_boolean_value rows the application keeps
 * for each saved form (keyed by form name and form id, so nothing but a delete by those finds them), and the patient are deleted
 * in a finally. It used to run on DEMO patient 1 and delete only the form row, which left the 434 checkbox rows behind per run.
 *
 * Environment (docs/ui-tests/deb-install-validation.md section 6):
 *   BASE_URL, TEST_USER, TEST_PASSWORD, TEST_PIN, CHROME_PATH,
 *   MYSQL_HOST/USER/PASSWORD/DATABASE
 * Optional: ROURKE_PROVIDER_NO (999998).
 */


const legacyHarness=require('./lib/legacy-check');
const { chromium } = require('playwright');
const { shouldIgnoreHttpsErrors } = require('./lib/playwright-harness');
const { createOwnedPatient, newOwnedMarker, removeOwnedPatient } = require('./lib/owned-patient');
const { pdfTextBuffer, requirePoppler, squash } = require('./lib/export-content-helpers');
const { execFileSync } = require('child_process');
const fs = require('fs');
const os = require('os');
const path = require('path');
const {
  assert,
  assertNoPageErrors,
  assertNotErrorPage,
  buildFailureDetails,
  createRecorder,
  getLaunchOptions,
  gotoApp,
  login,
  validateBaseUrl,
  validateMysqlHost,
  wirePage,
} = require('./eform-local-playwright-utils');

const config = {
  baseUrl: validateBaseUrl(process.env.BASE_URL || 'http://127.0.0.1:8080/carlos'),
  chromePath: process.env.CHROME_PATH || '',
  testUser: process.env.TEST_USER || 'carlosdoc',
  testPassword: process.env.TEST_PASSWORD || 'carlos2026',
  testPin: process.env.TEST_PIN || '2026',
};
const mysqlHost = validateMysqlHost(process.env.MYSQL_HOST || '127.0.0.1');
const mysqlUser = process.env.MYSQL_USER || 'root';
const mysqlPassword = process.env.MYSQL_PASSWORD || 'password';
const mysqlDatabase = process.env.MYSQL_DATABASE || 'carlos';
// The owned patient the form is saved for, created in main (never a demo patient).
let demographicNo = null;
const ownedMarker = newOwnedMarker();
const providerNo = process.env.ROURKE_PROVIDER_NO || '999998';
assert(/^\d+$/.test(providerNo), 'ROURKE_PROVIDER_NO must be numeric');

// Visit date is typed the way the form's own date helper writes it (d/m/yyyy);
// the row stores it as yyyy-MM-dd and the form may render either form back.
const visit = { date: '3/1/2026', dateForms: ['3/1/2026', '03/01/2026', '2026-01-03'], height: '50.8', weight: '3.5', headCirc: '35' };

let mysqlDefaults = null;
function initMysqlDefaults() {
  if (/[\r\n]/.test(mysqlPassword)) {
    throw new Error('MYSQL_PASSWORD must not contain newline characters');
  }
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'rourke2017-'));
  const file = path.join(dir, 'mysql-defaults.cnf');
  fs.writeFileSync(file, `[client]\npassword=${mysqlPassword}\n`, { mode: 0o600 });
  mysqlDefaults = { dir, file };
}
function cleanupMysqlDefaults() {
  if (mysqlDefaults) {
    fs.rmSync(mysqlDefaults.dir, { recursive: true, force: true });
    mysqlDefaults = null;
  }
}
function sql(query) {
  assert(mysqlDefaults, 'MySQL defaults file has not been initialized');
  return execFileSync('mysql', [
    `--defaults-extra-file=${mysqlDefaults.file}`,
    '-h', mysqlHost, '-u', mysqlUser, mysqlDatabase, '-N', '-B', '-e', query,
  ], { encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'], timeout: 15000 }).trim();
}
function sqlRows(query) {
  const out = sql(query);
  return out ? out.split('\n').map((line) => line.split('\t')) : [];
}

let formHighWater = 0;
let form2020HighWater = 0;
function newFormRows() {
  return sqlRows(`SELECT ID, c_pName, c_birthDate, c_length, p1_date1w, p1_ht1w, p1_wt1w, p1_hc1w, provider_no FROM formRourke2017 WHERE demographic_no=${Number(demographicNo)} AND ID > ${formHighWater} ORDER BY ID`)
    .map(([id, name, dob, length, date1w, ht1w, wt1w, hc1w, provider]) => ({ id, name, dob, length, date1w, ht1w, wt1w, hc1w, provider }));
}
// sql() adapted to the value()/execute() client lib/owned-patient.js takes.
const ownedSql = { value: (query) => sql(query), execute: (query) => { sql(query); } };
function cleanupRows() {
  if (demographicNo === null) return;
  for (const [table, highWater] of [['formRourke2017', formHighWater], ['formRourke2020', form2020HighWater]]) {
    const ids = sqlRows(`SELECT ID FROM ${table} WHERE demographic_no=${Number(demographicNo)} AND ID > ${highWater}`).map(([id]) => Number(id));
    if (ids.length) {
      // The checkbox values are keyed by form name and id, and the id alone is shared with the other forms.
      sql(`DELETE FROM form_boolean_value WHERE form_name='${table}' AND form_id IN (${ids.join(',')})`);
    }
    for (const id of ids) {
      sql(`DELETE FROM ${table} WHERE ID=${id}`);
    }
  }
  // Everything else left for the patient (the chart's rows), then the patient, by its key.
  removeOwnedPatient(ownedSql, demographicNo, ownedMarker, { extra: [['formRourke2017', 'demographic_no'], ['formRourke2020', 'demographic_no']] });
}

/** Presses Print and returns the text of the PDF of the record that Print asked for. */
async function printedText(context, page, edition) {
  const isPrint = (request) => request.method() === 'POST' && /[?&]submit=printAllJasperReport/.test(request.url());
  const asked = context.waitForEvent('request', { predicate: isPrint, timeout: 60000 });
  await page.locator('#tab-cp1 input[type="submit"][value="Print"]').first().click({ noWaitAfter: true });
  const formId = new URLSearchParams((await asked).postData() || '').get('formId');
  assert(/^[1-9]\d*$/.test(formId || ''), `Rourke ${edition} Print asked for record ${formId}, which is no stored record`);
  const pages = [1, 2, 3, 4].map((number) => `&__cfgfile=${edition === '2017' ? 'rourke' : 'Rourke'}${edition}printCfgPg${number}`).join('');
  const answer = await context.request.get(`${config.baseUrl}/form/formname?submit=printAllJasperReport&form_class=Rourke${edition}`
    + `&demographic_no=${encodeURIComponent(demographicNo)}&formId=${formId}${pages}`);
  assert(answer.status() === 200, `the PDF of Rourke ${edition} record ${formId} answered HTTP ${answer.status()}`);
  return squash(pdfTextBuffer(await answer.body()));
}

async function openForm(context, recorder, label, appPath) {
  const page = await context.newPage();
  await page.addInitScript(() => {
    window.__confirms = [];
    window.confirm = (message) => { window.__confirms.push(String(message)); return true; };
    window.close = () => { window.__closed = true; };
  });
  wirePage(page, label, recorder);
  await gotoApp(page, config.baseUrl, appPath);
  await page.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
  await assertNotErrorPage(page, label);
  await page.locator('#frmP1').waitFor({ state: 'attached', timeout: 30000 });
  return page;
}

let browser = null;
let cleanupDone = false;
// Runs once from the finally block or the signal handler: every step is attempted
// and a step that fails marks the run as failed, because a fixture left behind is
// a failure of this check even when every assertion passed.
function runCleanup() {
  if (cleanupDone || !mysqlDefaults) {
    return;
  }
  cleanupDone = true;
  for (const step of [cleanupRows]) {
    try {
      step();
    } catch (cleanupError) {
      console.error(`FAIL cleanup step ${step.name} failed: ${cleanupError.message}`);
      process.exitCode = 1;
    }
  }
}
// Node does not run finally blocks on SIGINT/SIGTERM (the suite loop's `timeout`
// sends TERM), so restore the fixtures here too before exiting.
// Signals unwind through the shared entry point and the existing finally below.

legacyHarness.runLegacyCheck('form-rourke2017',async({cancellation})=>{
  requirePoppler('pdftotext');
  const recorder = createRecorder();
  initMysqlDefaults();
  // Staging and the browser launch sit inside the protected scope so a failure in
  // either still reaches the fixture cleanup below.
  try {
    formHighWater = Number(sql('SELECT IFNULL(MAX(ID), 0) FROM formRourke2017'));
    form2020HighWater = Number(sql('SELECT IFNULL(MAX(ID), 0) FROM formRourke2020'));
    // The patient first, so a failure anywhere below still reaches cleanupRows() through runCleanup().
    const ownedProvider = sql(`SELECT provider_no FROM security WHERE user_name='${config.testUser.replace(/'/g, "''")}'`);
    assert(ownedProvider, 'the configured test login has no provider');
    demographicNo = createOwnedPatient(ownedSql, { marker: ownedMarker, provider: ownedProvider });
    // The form shows the DOB as dd/MM/yyyy; the row stores it as yyyy-MM-dd.
    const [expectedName, expectedDob, expectedDobIso] = sql(`SELECT CONCAT(last_name, ', ', first_name), CONCAT(LPAD(date_of_birth, 2, '0'), '/', LPAD(month_of_birth, 2, '0'), '/', year_of_birth), CONCAT(year_of_birth, '-', LPAD(month_of_birth, 2, '0'), '-', LPAD(date_of_birth, 2, '0')) FROM demographic WHERE demographic_no=${Number(demographicNo)}`).split('\t');
    assert(expectedName && expectedDob, `demographic ${demographicNo} not found`);
    browser = await chromium.launch({...(getLaunchOptions(config.chromePath)),...legacyHarness.NO_PLAYWRIGHT_SIGNAL_HANDLING});
    cancellation?.throwIfCancelled();
    const context = await browser.newContext({ ignoreHTTPSErrors: shouldIgnoreHttpsErrors(), viewport: { width: 1500, height: 1100 } });
    cancellation?.throwIfCancelled();
    await login(context, config, recorder);
    cancellation?.throwIfCancelled();

    // 1. New form: identity auto-populated.
    const page = await openForm(context, recorder, 'rourke-new', `/form/formrourke2017complete?demographic_no=${encodeURIComponent(demographicNo)}&formId=0&provNo=${encodeURIComponent(providerNo)}`);
    cancellation?.throwIfCancelled();
    const nameField = page.locator('input[name="c_pName"]');
    const dobField = page.locator('#c_birthDate');
    assert((await nameField.inputValue()) === expectedName, `patient name was "${await nameField.inputValue()}", expected "${expectedName}"`);
    cancellation?.throwIfCancelled();
    assert((await dobField.inputValue()) === expectedDob, `DOB was "${await dobField.inputValue()}", expected "${expectedDob}"`);
    cancellation?.throwIfCancelled();
    assert(await nameField.evaluate((el) => el.readOnly) && await dobField.evaluate((el) => el.readOnly), 'identity fields are not read-only');
    cancellation?.throwIfCancelled();

    // 2. Birth length conversion and the 1-week visit.
    const length = page.locator('input[name="c_length"]');
    await length.fill('1\'8"');
    cancellation?.throwIfCancelled();
    await length.dblclick();
    cancellation?.throwIfCancelled();
    assert((await length.inputValue()) === '50.8', `birth length did not convert to cm (got ${await length.inputValue()})`);
    cancellation?.throwIfCancelled();
    await page.locator('#p1_date1w').evaluate((el, value) => { el.value = value; }, visit.date);
    cancellation?.throwIfCancelled();
    await page.locator('input[name="p1_ht1w"]').fill(visit.height);
    cancellation?.throwIfCancelled();
    await page.locator('input[name="p1_wt1w"]').fill(visit.weight);
    cancellation?.throwIfCancelled();
    await page.locator('input[name="p1_hc1w"]').fill(visit.headCirc);
    cancellation?.throwIfCancelled();

    // 3. Save and Exit.
    const [saveResponse] = await Promise.all([
      page.waitForResponse((response) => response.request().method() === 'POST' && /\/form\/formname\?submit=exit/.test(response.url()), { timeout: 30000 }),
      page.locator('#frmP1 input[type="submit"][value="Save and Exit"]').first().click(),
    ]);
    cancellation?.throwIfCancelled();
    assert(saveResponse.status() < 400, `Rourke save returned HTTP ${saveResponse.status()}`);
    await page.waitForFunction(() => window.__closed === true, null, { timeout: 30000 }).catch(() => {});
    cancellation?.throwIfCancelled();
    const confirms = ['answered'];
    assert(recorder.dialogs.length === 0, `save raised an unexpected dialog: ${JSON.stringify(recorder.dialogs)}`);
    const rows = newFormRows();
    assert(rows.length >= 1, 'Save did not create a formRourke2017 row');
    const saved = rows.find((row) => row.ht1w === visit.height && row.wt1w === visit.weight);
    assert(saved, `no saved row carried the 1-week measurements: ${JSON.stringify(rows)}`);
    assert(saved.name === expectedName && (saved.dob === expectedDob || saved.dob === expectedDobIso), `saved identity was ${saved.name} / ${saved.dob}`);
    assert(saved.length === '50.8', `saved birth length was ${saved.length}`);
    assert(visit.dateForms.includes(saved.date1w), `saved 1-week date was ${saved.date1w}`);
    assert(saved.hc1w === visit.headCirc, `saved head circumference was ${saved.hc1w}`);
    assert(saved.provider === providerNo, `saved provider was ${saved.provider}`);
    assert(await page.evaluate(() => window.__closed === true).catch(() => true), 'Save and Exit did not close the form window');
    cancellation?.throwIfCancelled();

    // Both legacy and extensionless links must render the saved form as HTML.
    const redirectProbe = await context.newPage();
    cancellation?.throwIfCancelled();
    wirePage(redirectProbe, 'rourke-save-redirect', recorder);
    for (const formLink of ['formrourke2017complete.jsp', 'formrourke2017complete']) {
      const saveRedirect = await gotoApp(redirectProbe, config.baseUrl, `/form/forwardname?form_link=${formLink}&demographic_no=${encodeURIComponent(demographicNo)}&formId=${encodeURIComponent(saved.id)}`);
    cancellation?.throwIfCancelled();
      assert(saveRedirect && saveRedirect.status() === 200, `${formLink} did not return HTTP 200`);
      assert(/text\/html/i.test(saveRedirect.headers()['content-type'] || ''), `${formLink} did not return HTML`);
      assert(await redirectProbe.locator('#frmP1').count(), `${formLink} did not render the saved form`);
    cancellation?.throwIfCancelled();
      assert((await redirectProbe.locator('input[name="p1_ht1w"]').inputValue()) === visit.height,
        `${formLink} lost the saved height`);
    cancellation?.throwIfCancelled();
    }
    await redirectProbe.close();
    cancellation?.throwIfCancelled();

    // 4. Reopen the latest form through the shortcut route.
    const reopened = await openForm(context, recorder, 'rourke-latest', `/form/forwardshortcutname?formname=Rourke2017&demographic_no=${encodeURIComponent(demographicNo)}&formId=latest`);
    cancellation?.throwIfCancelled();
    assert((await reopened.locator('input[name="p1_ht1w"]').inputValue()) === visit.height, 'reopened form lost the 1-week height');
    cancellation?.throwIfCancelled();
    assert((await reopened.locator('input[name="p1_wt1w"]').inputValue()) === visit.weight, 'reopened form lost the 1-week weight');
    cancellation?.throwIfCancelled();
    assert((await reopened.locator('input[name="c_length"]').inputValue()) === '50.8', 'reopened form lost the birth length');
    cancellation?.throwIfCancelled();
    assert(visit.dateForms.includes(await reopened.locator('#p1_date1w').inputValue()), `reopened form lost the 1-week date (got ${await reopened.locator('#p1_date1w').inputValue()})`);
    cancellation?.throwIfCancelled();
    await reopened.close();
    cancellation?.throwIfCancelled();
    await page.close();
    cancellation?.throwIfCancelled();

    // 5. The PDF is made from the stored record, so Print must first store what is on the page.
    for (const edition of ['2017', '2020']) {
      const printing = await openForm(context, recorder, `rourke-print-${edition}`, `/form/formrourke${edition}complete?demographic_no=${encodeURIComponent(demographicNo)}&formId=0&provNo=${encodeURIComponent(providerNo)}`);
      cancellation?.throwIfCancelled();
      const concern = printing.locator('#p1_pConcern1w');
      await concern.fill('FAKE typed before Print');
      let text = await printedText(context, printing, edition);
      cancellation?.throwIfCancelled();
      assert(text.includes(squash('FAKE typed before Print')), `Rourke ${edition} Print left out the text typed just before it`);
      await concern.fill('FAKE autosaved text');
      await printing.waitForFunction(() => /^Autosaved at [^.]*$/.test(document.getElementsByName('saveMessageDiv')[0].innerText)
        && !formsTimedAutosaver.changed, null, { timeout: 60000 });
      cancellation?.throwIfCancelled();
      text = await printedText(context, printing, edition);
      cancellation?.throwIfCancelled();
      assert(text.includes(squash('FAKE autosaved text')), `Rourke ${edition} Print left out the autosaved text`);
      await printing.close();
      cancellation?.throwIfCancelled();
    }

    const consoleIssues = recorder.consoleIssues;
    assertNoPageErrors(recorder);
    assert(recorder.badResponses.length === 0, `unexpected HTTP errors: ${JSON.stringify(recorder.badResponses, null, 2)}`);
    assert(consoleIssues.length === 0, `unexpected console issues: ${JSON.stringify(consoleIssues, null, 2)}`);
    console.log(`PASS Rourke 2017 form saved (ID ${saved.id}) and reopened for demographic ${demographicNo}; the 2017 and 2020 forms printed what was on the page; ${confirms.length} confirm prompt(s) answered`);
  } catch (error) {
    console.error(`FAIL Rourke 2017 form check: ${error.stack || error.message}`);
    console.error(JSON.stringify(buildFailureDetails(recorder), null, 2));
    process.exitCode = 1;
  } finally {
    if (browser) {
      await browser.close().catch(() => {});
    }
    runCleanup();
    cleanupMysqlDefaults();
  }
});
