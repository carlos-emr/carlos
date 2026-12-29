#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * E-Chart form popup -> chart Forms module refresh (risk sweep "lost popup openers";
 * coverage plan §2.5 encounter forms, opener contracts).
 *
 * User path: Schedule ▸ Search ▸ Master Record ▸ E-Chart ▸ Forms module menu ▸
 * Growth 0-36m (form/formGrowth0_36, ViewFormController) ▸ Save and Exit
 * (form/formname?submit=exit -> encounter/close.jsp).
 * The chart refreshes a module after a tracked popup closes. Previously form/*
 * forwarded without COOP, severing the opener, and menu items registered no
 * reloadWindows entry. The common response filter and Forms menu tracking must
 * keep the opener live, register the popup and refresh after a successful save.
 * Asserts Save refreshes the chart while preserving its unsaved draft, Save and Exit
 * appends a historical version and closes, and reopening the template offers the
 * latest saved version, explicit blank creation, or Cancel. A second open chart
 * must not borrow the first patient's saved form.
 * Fixtures: two owned FAKE patients and one marker-named Forms-menu entry (clinic-wide, so EXCLUSIVE=1);
 * cleanup removes the entry, the owned formGrowth0_36 rows and the patients' support rows and verifies it.
 */
const h = require('./lib/playwright-harness');
const { revealAuditLink } = require('./lib/playwright-link-audit');
const { createOwnedPatient, newOwnedMarker, removeOwnedPatient } = require('./lib/owned-patient');
const { openMasterRecord } = require('./master-record-tabs-playwright-checks');
const { openChart, waitForNavbars } = require('./echart-navbar-modules-playwright-checks');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { documentChain, openerState, consumeClosingAbort } = require('./lib/popup-opener-helpers');

// A started form is listed as an item reopening the latest copy (forwardshortcutname, formId=latest);
// the module's menu entry for a NEW form is a different link (formGrowth0_36, formId=0).
const started = name => `a[onclick*="forwardshortcutname?formname=${name}&"]`;
const TABLE = 'formGrowth0_36';

/** The Forms-menu entry of this run. The shipped Growth 0-36m row is hidden and clinic-wide, so it is left alone. */
function registrationOf(marker) {
  // The chart's autocomplete crops names over 12 characters, and the shipped row must sort after this one:
  // the first registered name of a table labels its saved forms.
  return { name: `G36-${marker.slice(-8)}`, value: `../form/formGrowth0_36.jsp?fixture=${marker}&demographic_no=` };
}

function installOwnedFormCleanup(s) {
  const { sql, context, marker } = s;
  const patient = positiveId(s.patient, 'patient');
  h.assert(/^FAKE-PW[0-9a-f]{16}$/.test(marker), 'The fixture marker is invalid');
  const quotedMarker = h.sqlString(marker);
  const registration = registrationOf(marker);
  const registered = `form_name=${h.sqlString(registration.name)} AND form_value=${h.sqlString(registration.value)}`;
  const owner = () => h.assert(sql.value(`SELECT COUNT(*) FROM demographic WHERE demographic_no=${patient}
    AND last_name=${quotedMarker}`) === '1', 'Patient fixture ownership changed');
  const formCount = () => sql.value(`SELECT COUNT(*) FROM ${TABLE} WHERE demographic_no=${patient}`);
  owner();
  h.assert(formCount() === '0', 'A new fixture already has Growth 0-36m forms');
  s.cleanup(() => {
    const browser = context.browser();
    h.assert(browser && !browser.isConnected(), 'Growth fixtures retained: browser closure is unconfirmed');
    sql.execute(`DELETE FROM encounterForm WHERE ${registered}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM encounterForm WHERE ${registered}`) === '0', 'The owned Forms-menu entry remains');
    owner();
    sql.execute(`DELETE f FROM ${TABLE} f
      INNER JOIN demographic d ON d.demographic_no=f.demographic_no
      WHERE f.demographic_no=${patient} AND d.last_name=${quotedMarker}`);
    owner();
    h.assert(formCount() === '0', 'Owned Growth 0-36m forms remain after cleanup');
  });
  sql.execute(`INSERT INTO encounterForm (form_value,form_name,form_table,hidden)
    SELECT ${h.sqlString(registration.value)},${h.sqlString(registration.name)},${h.sqlString(TABLE)},COALESCE(MAX(hidden),0)+1 FROM encounterForm`);
  return registration;
}

function positiveId(value, label) {
  const text = String(value);
  h.assert(/^[1-9]\d*$/.test(text) && text.length <= 10 && BigInt(text) <= 2147483647n,
    `The owned ${label} identity is invalid`);
  return text;
}

async function workflow(s) {
  const { sql, patient } = s;
  const chain = documentChain(s.context);
  const rows = () => sql.value(`SELECT COUNT(*) FROM ${TABLE} WHERE demographic_no=${patient}`);
  const FORM = installOwnedFormCleanup(s).name;
  const STARTED = started(FORM);
  const REOPEN = `forwardshortcutname?formname=${FORM}&`;
  const MENU = `#forms .menu a[data-encounter-form-name="${FORM}"]`;
  const chart = await s.chart();
  const module = chart.locator('#forms');
  let form;
  let state;
  let firstSavedCompletion;

  await s.step('Forms ▸ Growth 0-36m opens the form for the owned patient while the Forms module lists none', async () => {
    h.assert(await module.locator(STARTED).count() === 0,
      'The Forms module already lists a saved Growth form for a new patient');
    const link = chart.locator(MENU);
    await revealAuditLink(chart, link, 20000);
    form = await s.popup(chart, link, 'growth036');
    h.assert(new URL(form.url()).searchParams.get('demographic_no') === patient, 'The form opened for another patient');
    await form.locator('input[name="formId"]').first().waitFor({state: 'attached'});
    state = await openerState(form);
    h.assert(state === 'live', 'The new form must retain its chart opener before saving');
    const windowName = await form.evaluate(() => window.name);
    h.assert(await chart.evaluate(name => Boolean(reloadWindows[name]) && reloadWindows[name + 'div'] === 'forms', windowName),
      'The Forms menu did not register the popup for module refresh');
  });

  await s.step('Save refreshes Forms while the form stays open and leaves the encounter draft untouched', async () => {
    const draft = chart.locator('textarea[name="caseNote_note"]');
    await draft.fill(s.marker + ' unsaved encounter draft');
    await h.withExpectedDialogs(form, async () => {
      await form.getByRole('button', {name: 'Save', exact: true}).first().click();
      await form.waitForURL(url => url.pathname.endsWith('/form/forwardname'));
      await form.locator('input[name="formId"]').first().waitFor({state: 'attached'});
    }, {accept: true});
    await module.locator(STARTED).first().waitFor({state: 'attached', timeout: 15000});
    h.assert(rows() === '1', 'Save did not write exactly one initial version');
    h.assert(!form.isClosed(), 'Ordinary Save closed the form');
    h.assert(await draft.inputValue() === s.marker + ' unsaved encounter draft', 'Save changed the encounter draft');
    // The chart's autocomplete actions are template closures and, for modules such as Forms, legacy
    // expression strings (menuAction dispatches on the type, since #6103): only a string can name the form.
    await chart.waitForFunction(reopen => autoCompList.some(key =>
      typeof autoCompleted[key] === 'string' && autoCompleted[key].includes(reopen)), REOPEN);
    firstSavedCompletion = await chart.evaluate(reopen => autoCompList.find(key =>
      typeof autoCompleted[key] === 'string' && autoCompleted[key].includes(reopen)), REOPEN);
  });

  // Saving must refresh the chart through its tracked popup handle.
  await s.step('Save and Exit stores the form, closes it, and the chart Forms module lists it without a reload', async () => {
    // A later edit second produces a different dated completion key.
    await expectValue(sql, `SELECT NOW()>MAX(formEdited) FROM ${TABLE} WHERE demographic_no=${patient}`, '1',
      'The second save must have a later edit time to exercise replacement of dated suggestions');
    const closed = form.waitForEvent('close', { timeout: 30000 }).then(() => true, () => false);
    const failuresBefore = s.recorder.requestFailures.length;
    await h.withExpectedDialogs(form, async () => {
      await form.getByRole('button', {name: 'Save and Exit', exact: true}).first().click({ noWaitAfter: true });
      await expectValue(sql, `SELECT COUNT(*) FROM ${TABLE} WHERE demographic_no=${patient}`, '2',
        'Save and Exit did not append exactly one Growth 0-36m version');
    }, { accept: true });
    h.assert(await closed, `The form saved but did not close (documents: ${chain.describe(form)})`);
    consumeClosingAbort(s.recorder, failuresBefore, 'growth036');
    const saved = module.locator(STARTED);
    await saved.first().waitFor({ state: 'attached', timeout: 15000 }).catch(() => {});
    h.assert(await saved.count() > 0,
      `The chart's Forms module never listed the saved form (the form popup's window.opener was ${state}; `
      + `form documents: ${chain.describe(form)})`);
    await chart.waitForFunction(({oldKey, reopen}) => autoCompList.some(key => key !== oldKey &&
      typeof autoCompleted[key] === 'string' && autoCompleted[key].includes(reopen)), {oldKey: firstSavedCompletion, reopen: REOPEN});
    const completionState = await chart.evaluate(({oldKey, reopen}) => ({
      current: autoCompList.filter(key => typeof autoCompleted[key] === 'string' && autoCompleted[key].includes(reopen)),
      stale: autoCompList.includes(oldKey) || Object.hasOwn(autoCompleted, oldKey) || Object.hasOwn(itemColours, oldKey),
    }), {oldKey: firstSavedCompletion, reopen: REOPEN});
    h.assert(completionState.current.length === 1 && !completionState.stale,
      'Forms refresh left an obsolete dated autocomplete choice, action or colour');
  });
  await s.step('A second open chart with no saved form opens blank without borrowing the first chart record', async () => {
    const marker = newOwnedMarker();
    const otherPatient = createOwnedPatient(sql, {marker, provider: s.provider});
    s.cleanup(() => removeOwnedPatient(sql, otherPatient, marker));
    const secondSchedule = await s.context.newPage();
    await secondSchedule.goto(s.schedule.url(), {waitUntil: 'domcontentloaded'});
    const {masterPage} = await openMasterRecord(s.context, secondSchedule, s.recorder, {
      searchTerm: marker, preferredDemographicNo: otherPatient, timeout: 20000,
    });
    const otherChart = await openChart(s.context, masterPage, s.recorder, 20000);
    await waitForNavbars(otherChart, 20000);
    const link = otherChart.locator(MENU);
    await revealAuditLink(otherChart, link, 20000);
    const blank = await s.popup(otherChart, link, 'other-chart-growth');
    h.assert(new URL(blank.url()).searchParams.get('demographic_no') === otherPatient, 'The second chart opened the first patient');
    h.assert(await blank.locator('input[name="formId"]').first().inputValue() === '0', 'The second chart borrowed a saved form');
    await blank.close();
    await chart.bringToFront();
  });

  await s.step('Reopening the template warns before starting blank, and Cancel creates no record', async () => {
    const link = chart.locator(MENU);
    await revealAuditLink(chart, link, 20000);
    await link.click();
    const dialog = chart.getByRole('dialog', {name: 'Saved form exists'});
    await dialog.waitFor();
    await dialog.getByRole('button', {name: 'Cancel', exact: true}).click();
    h.assert(rows() === '2', 'Cancelling the new form changed saved versions');
  });

  await s.step('Open the existing version reuses the latest saved form instead of a blank instance', async () => {
    const link = chart.locator(MENU);
    await revealAuditLink(chart, link, 20000);
    await link.click();
    const dialog = chart.getByRole('dialog', {name: 'Saved form exists'});
    await dialog.waitFor();
    const existing = await s.popup(chart, dialog.getByRole('button', {name: 'Open the existing version', exact: true}), 'growth-existing');
    const id = sql.value(`SELECT ID FROM ${TABLE} WHERE demographic_no=${patient} ORDER BY ID DESC LIMIT 1`);
    h.assert(await existing.locator('input[name="formId"]').first().inputValue() === id,
      'The existing-version choice opened a blank or different form');
    h.assert(await existing.evaluate(() => window.name.endsWith('started')), 'The existing-version choice did not reuse the started-form window name');
    await existing.close();
    h.assert(rows() === '2', 'Opening the saved form changed its versions');
  });

  await s.step('Form autocomplete dispatches the same saved-form guard and Cancel preserves history', async () => {
    const search = chart.locator('#enTemplate');
    await search.fill('');
    await search.pressSequentially(FORM, {delay: 40});
    const suggestion = chart.locator('#enTemplate_list li').filter({hasText: `${FORM} (new)`});
    await suggestion.waitFor({state: 'visible'});
    h.assert(await suggestion.count() === 1, 'Forms refresh duplicated the autocomplete suggestion');
    await suggestion.click();
    const dialog = chart.getByRole('dialog', {name: 'Saved form exists'});
    await dialog.waitFor();
    await dialog.getByRole('button', {name: 'Cancel', exact: true}).click();
    h.assert(rows() === '2', 'Cancelling autocomplete changed saved versions');
  });

  await s.step('The packaged form check accepts the signed-int maximum while WAF attack controls remain blocked', async () => {
    const endpoint = new URL(s.config.baseUrl + '/encounter/formExists');
    endpoint.searchParams.set('demographicNo', patient);
    endpoint.searchParams.set('appointmentNo', '2147483647');
    endpoint.searchParams.set('formname', FORM);
    const valid = await s.context.request.get(endpoint.href);
    h.assert(valid.status() === 200, 'The front door blocked a valid maximum appointment ID');
    const result = await valid.json();
    h.assert(result.exists && new URL(result.url, chart.url()).searchParams.get('appointmentNo') === '2147483647',
      'The form check truncated the maximum appointment ID');

    // Missing formname rejects before a patient lookup: test the WAF's patient-ID
    // handling without reading an unowned chart or advancing demographic AUTO_INCREMENT.
    const maxPatient = new URL(endpoint);
    maxPatient.searchParams.set('demographicNo', '2147483647');
    maxPatient.searchParams.delete('formname');
    h.assert((await s.context.request.get(maxPatient.href)).status() === 400,
      'The front door blocked the maximum patient ID before application validation');

    for (const [key, value] of [['appointmentNo', '2147483648'], ['probe', '2147483647'], ['appointmentNo', "1' OR '1'='1"]]) {
      const attack = new URL(endpoint);
      attack.searchParams.set(key, value);
      h.assert((await s.context.request.get(attack.href)).status() === 403,
        `The WAF failed to block its ${key} attack control`);
    }
    const otherRoute = new URL(endpoint);
    otherRoute.pathname += 'Unregistered';
    h.assert((await s.context.request.get(otherRoute.href)).status() === 403,
      'The maximum-ID exception leaked to another route');
  });

  await s.step('Create a new blank version remains available only after an explicit choice', async () => {
    const link = chart.locator(MENU);
    await revealAuditLink(chart, link, 20000);
    await link.click();
    const dialog = chart.getByRole('dialog', {name: 'Saved form exists'});
    await dialog.waitFor();
    const blank = await s.popup(chart, dialog.getByRole('button', {name: 'Create a new blank version', exact: true}), 'growth-blank');
    h.assert(await blank.locator('input[name="formId"]').first().inputValue() === '0',
      'The explicit blank choice did not start a new form');
    await blank.close();
    h.assert(rows() === '2', 'Opening a blank form unexpectedly saved a version');
  });

}

if (require.main === module) runWorkflow('popup-opener-echart-forms', workflow, { openPatient: true });
module.exports = { workflow, installOwnedFormCleanup, registrationOf };
