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
 * Browser check for creating a tickler via a lab macro, the "via macro"
 * half of "ticklers work, both manually and via macro" from the alpha-11
 * report. tickler-crud-playwright-checks.js covers the manual half.
 *
 * Macros are per-provider lab recall macros (Preferences > Lab Recall
 * Macros). The demo seed ships none, so the check:
 *
 *   1. defines a macro through the preferences page (name, acknowledge
 *      comment, tickler message, assignee, 2 weeks) and asserts the
 *      provider's labMacroJSON property carries it;
 *   2. opens a lab result routed to the provider and still unacknowledged
 *      (the Macros dropdown only renders then); first POSTs the same macro run
 *      with another patient's demographicNo and asserts it is refused as a
 *      whole (success=false, lab still unacknowledged, no tickler), then runs
 *      the macro from the dropdown and asserts the JSON success reply and
 *      that the lab window closed itself;
 *   3. asserts the tickler row: message, patient from the lab, assignee,
 *      creator, service date = today + 14 days, priority default, plus the
 *      ticklerdocs row back to the lab (#3984), and that the lab is now
 *      acknowledged with the macro's comment;
 *   4. asserts the new tickler appears in the tickler list (date window
 *      widened to the recall date) for that patient.
 *
 * Fixture: an owned copy of a demo lab, with its own accession, routing, locks and review metadata; an unacknowledged providerLabRouting row for the provider on the
 * first HL7 lab that has a patient, restored on cleanup along with the
 * tickler rows and the macro property (only when the check created it).
 *
 * Environment (docs/ui-tests/deb-install-validation.md section 6):
 *   BASE_URL, TEST_USER, TEST_PASSWORD, TEST_PIN, CHROME_PATH,
 *   MYSQL_HOST/USER/PASSWORD/DATABASE
 * Optional: MACRO_PROVIDER_NO (999998, the logged-in provider), MACRO_LAB_NO.
 */


const legacyHarness=require('./lib/legacy-check');
const {createOwnedLab}=require('./lib/owned-lab');
const {LOCK_NOT_SHARED}=require('./lab-forwarding-rules-playwright-checks');
const { chromium } = require('playwright');
const { shouldIgnoreHttpsErrors } = require('./lib/playwright-harness');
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
const providerNo = process.env.MACRO_PROVIDER_NO || '999998';
assert(/^\d+$/.test(providerNo), 'MACRO_PROVIDER_NO must be numeric');

const stamp = `PW_MACRO_${Date.now()}`;
const macroName = `${stamp} recall`;
const ackComment = `${stamp} reviewed`;
const ticklerMessage = `${stamp} call patient`;

let mysqlDefaults = null;
function initMysqlDefaults() {
  if (/[\r\n]/.test(mysqlPassword)) {
    throw new Error('MYSQL_PASSWORD must not contain newline characters');
  }
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'lab-macro-'));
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
function escapeSql(value) {
  return String(value).replace(/\\/g, '\\\\').replace(/'/g, "''");
}

const fixture = { labNo: null, demographicNo: null, routingCreated: false, routingBefore: null, macroPropertyBefore: undefined };

function macroProperty() {
  const out = sql(`SELECT IFNULL(value, '') FROM property WHERE provider_no='${escapeSql(providerNo)}' AND name='labMacroJSON' ORDER BY id DESC LIMIT 1`);
  return out === '' && sql(`SELECT COUNT(*) FROM property WHERE provider_no='${escapeSql(providerNo)}' AND name='labMacroJSON'`) === '0' ? null : out;
}

const {cloneLab,removeOwnedLab}=createOwnedLab({sql,sqlRows,lockNotShared:LOCK_NOT_SHARED});

/** Clone a linked HL7 lab and prepare only the owned clone for the native macro, leaving the source lab unchanged. */
function stageLabRouting() {
  const chosen = process.env.MACRO_LAB_NO
    ? sql(`SELECT lab_no, demographic_no FROM patientLabRouting WHERE lab_type='HL7' AND lab_no=${Number(process.env.MACRO_LAB_NO)} LIMIT 1`)
    : sql('SELECT lab_no, demographic_no FROM patientLabRouting WHERE lab_type=\'HL7\' AND demographic_no > 0 ORDER BY lab_no LIMIT 1');
  assert(chosen, 'no HL7 lab linked to a patient is available to run the macro on');
  const [template,demographicNo]=chosen.split('\t');
  fixture.demographicNo=demographicNo;
  fixture.labNo=cloneLab(template);
  const routing = sql(`SELECT id, status, IFNULL(comment,'') FROM providerLabRouting WHERE lab_no=${Number(fixture.labNo)} AND lab_type='HL7' AND provider_no='${escapeSql(providerNo)}' ORDER BY id DESC LIMIT 1`);
  if (routing) {
    const [id, status, comment] = routing.split('\t');
    fixture.routingBefore = { id, status, comment };
    sql(`UPDATE providerLabRouting SET status='N', comment='' WHERE id=${Number(id)}`);
  } else {
    sql(`INSERT INTO providerLabRouting (provider_no, lab_no, status, comment, timestamp, lab_type) VALUES ('${escapeSql(providerNo)}', ${Number(fixture.labNo)}, 'N', '', NOW(), 'HL7')`);
    fixture.routingCreated = true;
  }
}

function ticklerRows() {
  return sqlRows(`SELECT tickler_no, demographic_no, status, priority, task_assigned_to, creator, DATE(service_date), message FROM tickler WHERE message='${escapeSql(ticklerMessage)}' ORDER BY tickler_no`)
    .map(([id, demoNo, status, priority, assignee, creator, serviceDate, message]) => ({ id, demoNo, status, priority, assignee, creator, serviceDate, message }));
}

function cleanupRows() {
  for (const row of ticklerRows()) {
    sql(`DELETE FROM ticklerdocs WHERE tickler_id=${Number(row.id)}`);
    sql(`DELETE FROM tickler_comments WHERE tickler_no=${Number(row.id)}`);
    sql(`DELETE FROM tickler WHERE tickler_no=${Number(row.id)}`);
  }
  if (fixture.routingCreated) {
    sql(`DELETE FROM providerLabRouting WHERE lab_no=${Number(fixture.labNo)} AND lab_type='HL7' AND provider_no='${escapeSql(providerNo)}'`);
  } else if (fixture.routingBefore) {
    sql(`UPDATE providerLabRouting SET status='${escapeSql(fixture.routingBefore.status)}', comment='${escapeSql(fixture.routingBefore.comment)}' WHERE id=${Number(fixture.routingBefore.id)}`);
  }
  if (fixture.macroPropertyBefore === null) {
    sql(`DELETE FROM property WHERE provider_no='${escapeSql(providerNo)}' AND name='labMacroJSON'`);
  } else if (typeof fixture.macroPropertyBefore === 'string') {
    sql(`UPDATE property SET value='${escapeSql(fixture.macroPropertyBefore)}' WHERE provider_no='${escapeSql(providerNo)}' AND name='labMacroJSON'`);
  }
}

let browser = null;
let cleanupDone = false;
// Runs once from the finally block or the signal handler: every step is attempted
// and a step that fails marks the run as failed, because a fixture left behind is
// a failure of this check even when every assertion passed.
/** Attempt each owned cleanup once and mark the run failed if any rows or attached lab cannot be safely retired. */
function runCleanup() {
  if (cleanupDone || !mysqlDefaults) {
    return;
  }
  cleanupDone = true;
  const retireLab=()=>{
    if(fixture.labNo)assert(sql(`SELECT COUNT(*) FROM ticklerdocs WHERE doctype='L' AND lab_type='HL7' AND document_no=${Number(fixture.labNo)}`)==='0','Retaining owned macro lab while attachments remain');
    removeOwnedLab();
  };
  for (const step of [cleanupRows,retireLab]) {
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

legacyHarness.runLegacyCheck('lab-macro-tickler',async({cancellation})=>{
  const recorder = createRecorder();
  initMysqlDefaults();
  // Staging and the browser launch sit inside the protected scope so a failure in
  // either still reaches the fixture cleanup below.
  try {
    fixture.macroPropertyBefore = macroProperty();
    stageLabRouting();
    browser = await chromium.launch({...(getLaunchOptions(config.chromePath)),...legacyHarness.NO_PLAYWRIGHT_SIGNAL_HANDLING});
    cancellation?.throwIfCancelled();
    const context = await browser.newContext({ ignoreHTTPSErrors: shouldIgnoreHttpsErrors(), viewport: { width: 1400, height: 1100 } });
    cancellation?.throwIfCancelled();
    await login(context, config, recorder);
    cancellation?.throwIfCancelled();

    // 1. Define the macro in preferences.
    const prefs = await context.newPage();
    cancellation?.throwIfCancelled();
    wirePage(prefs, 'macro-prefs', recorder);
    await gotoApp(prefs, config.baseUrl, '/setProviderStaleDate?method=viewLabMacroPrefs');
    cancellation?.throwIfCancelled();
    await prefs.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
    cancellation?.throwIfCancelled();
    await assertNotErrorPage(prefs, 'lab macro preferences');
    cancellation?.throwIfCancelled();
    await prefs.locator('#name_new').fill(macroName);
    cancellation?.throwIfCancelled();
    await prefs.locator('#comment_new').fill(ackComment);
    cancellation?.throwIfCancelled();
    await prefs.locator('#message_new').fill(ticklerMessage);
    cancellation?.throwIfCancelled();
    await prefs.locator('#ticklerTo_new').selectOption(providerNo);
    cancellation?.throwIfCancelled();
    await prefs.locator('#quantity_new').fill('2');
    cancellation?.throwIfCancelled();
    await prefs.locator('#timeUnits_new').selectOption('7');
    cancellation?.throwIfCancelled();
    const [prefsSave] = await Promise.all([
      prefs.waitForResponse((response) => response.request().method() === 'POST' && /\/setProviderStaleDate/.test(response.url()), { timeout: 30000 }),
      prefs.locator('form[name="labMacroPrefsForm"] input[type="submit"][value="Save"]').first().click(),
    ]);
    cancellation?.throwIfCancelled();
    assert(prefsSave.status() < 400, `macro preferences save returned HTTP ${prefsSave.status()}`);
    await prefs.waitForLoadState('domcontentloaded', { timeout: 30000 }).catch(() => {});
    cancellation?.throwIfCancelled();
    const stored = macroProperty();
    assert(stored && stored.includes(macroName), `labMacroJSON property did not store the macro: ${stored}`);
    const macros = JSON.parse(stored);
    const macro = macros.find((entry) => entry.name === macroName);
    assert(macro && macro.tickler && macro.tickler.taskAssignedTo === providerNo && macro.tickler.message === ticklerMessage
      && String(macro.tickler.quantity) === '2' && String(macro.tickler.timeUnits) === '7' && macro.acknowledge && macro.acknowledge.comment === ackComment,
    `stored macro definition was ${JSON.stringify(macro)}`);
    await prefs.close();
    cancellation?.throwIfCancelled();

    // 2. Run it from the lab result.
    const lab = await context.newPage();
    cancellation?.throwIfCancelled();
    await lab.addInitScript(() => { window.close = () => { window.__closed = true; }; });
    cancellation?.throwIfCancelled();
    wirePage(lab, 'lab-display', recorder);
    await gotoApp(lab, config.baseUrl, `/lab/CA/ALL/ViewLabDisplay?segmentID=${encodeURIComponent(fixture.labNo)}&providerNo=${encodeURIComponent(providerNo)}&searchProviderNo=${encodeURIComponent(providerNo)}&status=N`);
    cancellation?.throwIfCancelled();
    await lab.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
    cancellation?.throwIfCancelled();
    await assertNotErrorPage(lab, 'lab display');
    cancellation?.throwIfCancelled();
    const macroMenu = lab.locator('.macro-dropdown');
    assert(await macroMenu.count(), 'lab display did not render the Macros dropdown for an unacknowledged lab with macros defined');
    cancellation?.throwIfCancelled();

    // 2a. A crafted run naming another patient must be refused as a whole: the attachment is
    // validated before the acknowledgement, so the lab stays unacknowledged and no tickler
    // is created (#3984). Same POST the page makes, with the demographicNo swapped.
    const foreignDemographicNo = sql(`SELECT demographic_no FROM demographic WHERE demographic_no<>${Number(fixture.demographicNo)} AND demographic_no>0 ORDER BY demographic_no LIMIT 1`);
    if (foreignDemographicNo) {
      const refused = await lab.evaluate(async ({ ctx, name, demographicNo, labNo }) => {
        const params = new URLSearchParams();
        const formEl = document.getElementById(`acknowledgeForm_${labNo}`) || document.querySelector(`form[name="acknowledgeForm_${labNo}"]`);
        if (formEl) new FormData(formEl).forEach((value, key) => params.append(key, value));
        const token = document.querySelector('input[name="CSRF-TOKEN"]');
        if (!params.has('CSRF-TOKEN')) params.append('CSRF-TOKEN', token ? token.value : '');
        const response = await fetch(`${ctx}/oscarMDS/RunMacro?name=${encodeURIComponent(name)}&demographicNo=${encodeURIComponent(demographicNo)}`, {
          method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' }, body: params.toString(), credentials: 'same-origin',
        });
        return { status: response.status, text: await response.text() };
      }, { ctx: config.baseUrl.pathname, name: macroName, demographicNo: foreignDemographicNo, labNo: fixture.labNo });
    cancellation?.throwIfCancelled();
      const refusedJson = (() => { try { return JSON.parse(refused.text); } catch (e) { return null; } })();
      assert(refusedJson && refusedJson.success === false && refusedJson.acknowledged !== true,
        `macro run for another patient was not refused: HTTP ${refused.status} ${refused.text.slice(0, 200)}`);
      assert(ticklerRows().length === 0, 'macro run for another patient created a tickler');
      const untouched = sql(`SELECT status FROM providerLabRouting WHERE lab_no=${Number(fixture.labNo)} AND lab_type='HL7' AND provider_no='${escapeSql(providerNo)}' ORDER BY id DESC LIMIT 1`);
      assert(untouched === 'N', `macro run for another patient acknowledged the lab (routing status "${untouched}")`);
      // The page's recorder flags 4xx/5xx; a refused macro answers 200 with success=false.
    } else {
      console.log('SKIP crafted foreign-patient macro: only one patient in this database');
    }
    await macroMenu.locator('button.dropdown-toggle').click();
    cancellation?.throwIfCancelled();
    const entry = macroMenu.locator('a.dropdown-item', { hasText: macroName }).first();
    await entry.waitFor({ state: 'visible', timeout: 15000 });
    cancellation?.throwIfCancelled();
    const [runResponse] = await Promise.all([
      lab.waitForResponse((response) => response.request().method() === 'POST' && /\/oscarMDS\/RunMacro\?/.test(response.url()), { timeout: 30000 }),
      entry.click(),
    ]);
    cancellation?.throwIfCancelled();
    assert(runResponse.status() === 200, `RunMacro returned HTTP ${runResponse.status()}`);
    const runJson = await runResponse.json().catch(() => null);
    cancellation?.throwIfCancelled();
    assert(runJson && runJson.success === true, `RunMacro reply was ${JSON.stringify(runJson)}`);
    assert(new URL(runResponse.url()).searchParams.get('demographicNo') === fixture.demographicNo, 'RunMacro was not sent with the lab\'s patient');
    await lab.waitForFunction(() => window.__closed === true, null, { timeout: 15000 });
    cancellation?.throwIfCancelled();
    assert(recorder.dialogs.length === 0, `running the macro raised a dialog: ${JSON.stringify(recorder.dialogs)}`);

    // 3. Tickler + lab acknowledgement.
    const ticklers = ticklerRows();
    assert(ticklers.length === 1, `expected one tickler from the macro, found ${ticklers.length}`);
    const tickler = ticklers[0];
    assert(tickler.demoNo === fixture.demographicNo, `tickler patient ${tickler.demoNo}, expected ${fixture.demographicNo}`);
    assert(tickler.assignee === providerNo && tickler.creator === providerNo, `tickler assignee/creator were ${tickler.assignee}/${tickler.creator}`);
    assert(tickler.status === 'A', `tickler status was ${tickler.status}`);
    assert(tickler.serviceDate === sql('SELECT DATE(NOW() + INTERVAL 14 DAY)'), `tickler service date ${tickler.serviceDate} was not 2 weeks out`);
    // The macro attaches the lab through ticklerdocs (#3984): a live lab row carrying its source
    // and the authenticated provider, never the request's provider.
    const link = sql(`SELECT doctype, lab_type, document_no, provider_no, deleted IS NULL FROM ticklerdocs WHERE tickler_id=${Number(tickler.id)}`);
    assert(link === `L\tHL7\t${fixture.labNo}\t${providerNo}\t1`, `ticklerdocs row was "${link}"`);
    const routing = sql(`SELECT status, IFNULL(comment,'') FROM providerLabRouting WHERE lab_no=${Number(fixture.labNo)} AND lab_type='HL7' AND provider_no='${escapeSql(providerNo)}' ORDER BY id DESC LIMIT 1`);
    assert(routing === `A\t${ackComment}`, `lab routing after the macro was "${routing}"`);

    // 4. In the patient's tickler list.
    const list = await context.newPage();
    cancellation?.throwIfCancelled();
    wirePage(list, 'tickler-list', recorder);
    await gotoApp(list, config.baseUrl, `/tickler/ViewTicklerMain?ticklerview=A&demoview=${encodeURIComponent(fixture.demographicNo)}`);
    cancellation?.throwIfCancelled();
    await list.waitForFunction((needle) => document.body.innerText.includes(needle), ticklerMessage, { timeout: 30000 });
    cancellation?.throwIfCancelled();
    const listRow = list.locator('#ticklerResults tbody tr', { hasText: ticklerMessage }).first();
    assert((await listRow.innerText()).includes(sql(`SELECT CONCAT(last_name, ', ', first_name) FROM demographic WHERE demographic_no=${Number(fixture.demographicNo)}`).split(',')[0]),
      'tickler list row did not show the lab\'s patient');
    cancellation?.throwIfCancelled();
    await list.close();
    cancellation?.throwIfCancelled();

    assertNoPageErrors(recorder);
    assert(recorder.badResponses.length === 0, `unexpected HTTP errors: ${JSON.stringify(recorder.badResponses, null, 2)}`);
    assert(recorder.consoleIssues.length === 0, `unexpected console issues: ${JSON.stringify(recorder.consoleIssues, null, 2)}`);
    console.log(`PASS lab macro "${macroName}" created tickler ${tickler.id} for demographic ${fixture.demographicNo} from lab ${fixture.labNo} and acknowledged the lab; a run naming another patient was refused without acknowledging`);
  } catch (error) {
    console.error(`FAIL lab macro tickler check: ${error.stack || error.message}`);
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
