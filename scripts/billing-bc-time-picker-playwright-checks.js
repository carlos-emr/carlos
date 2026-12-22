#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * billing-bc-time-picker — issue #6937: a service time picked with the mouse was not billed.
 *
 * WHY THIS CHECK EXISTS. The BC bill form posts its service start and end times in hidden hour and
 * minute fields, which the page filled only when the time field lost focus. A time picked with the
 * mouse is set by the picker after the field has already lost focus, so the bill carried no time (a
 * code that needs one was refused) or the time picked before. The page now copies the time on change
 * as well. scripts/bc-bill-service-time.test.js runs the same handlers without a browser.
 *
 * User path: Master record ▸ Create Invoice (the BC bill form, popup) ▸ billing physician, bill type
 * MSP ▸ fee code and units ▸ diagnosis ▸ Start: open the clock picker, raise the hour and the minute
 * with the mouse, click away ▸ End: the same ▸ Continue (the review) ▸ Save Bill.
 *
 * Asserted, on the workflow's own FAKE patient made a BC patient:
 *   1. After each pick, the hidden hour and minute fields hold the time the field shows.
 *   2. Continue posts those times, and Save Bill stores them on the billingmaster line as HHMM.
 *
 * Fixtures: one billing physician (a clone of the test login's provider with a FAKE practitioner and
 * payee number), one BC fee code and one diagnostic code described by the run marker. Cleanup deletes
 * every BC billing row of the patient, then the codes and the physician, and asserts each is gone.
 * BC installs only (billregion=BC).
 *
 * Expected: PASS. Without the fix step 1 fails: the hidden fields stay empty after a mouse pick.
 */
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { expectValue, runWorkflow } = require('./lib/workflow-session');
const bc = require('./lib/bc-billing-fixture');
const { masterRecordLink } = require('./lib/master-record-link');

const TIMEOUT = 30000;
const FEE = '12.34';

function createCodes(s) {
  const { sql, marker } = s;
  const q = h.sqlString;
  const codes = {};
  s.cleanup(() => {
    if (codes.fee) sql.execute(`DELETE FROM billingservice WHERE service_code=${q(codes.fee)} AND description=${q(`${marker} fee`)}`);
    if (codes.dx) sql.execute(`DELETE FROM diagnosticcode WHERE diagnostic_code=${q(codes.dx)} AND description=${q(`${marker} diagnosis`)}`);
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM billingservice WHERE description LIKE ${q(`${marker}%`)})
      + (SELECT COUNT(*) FROM diagnosticcode WHERE description LIKE ${q(`${marker}%`)})`) === '0', 'The owned fee or diagnostic code was not removed');
  });
  codes.fee = bc.unusedNumber('9', 5, c => sql.value(`SELECT COUNT(*) FROM billingservice WHERE service_code=${q(c)}`) !== '0');
  sql.execute(`INSERT INTO billingservice (service_code,description,value,percentage,billingservice_date,specialty,region,anaesthesia)
    VALUES (${q(codes.fee)},${q(`${marker} fee`)},${q(FEE)},'',DATE_SUB(CURDATE(),INTERVAL 1 YEAR),'','BC','00')`);
  codes.dx = bc.unusedNumber('Z', 5, c => sql.value(`SELECT COUNT(*) FROM diagnosticcode WHERE diagnostic_code=${q(c)}`) !== '0');
  sql.execute(`INSERT INTO diagnosticcode (diagnostic_code,description,status,region)
    VALUES (${q(codes.dx)},${q(`${marker} diagnosis`)},'A','BC')`);
  return codes;
}

/** Opens the clock picker of `fieldId`, raises the hour twice and the minute once by mouse, and clicks away. */
async function pickByMouse(form, fieldId) {
  const field = form.locator(`#${fieldId}`);
  await field.click();
  const picker = form.locator('.flatpickr-calendar.open');
  await picker.waitFor({ state: 'visible', timeout: TIMEOUT });
  await picker.locator('.flatpickr-hour').locator('xpath=following-sibling::span[contains(@class,"arrowUp")]').click();
  await picker.locator('.flatpickr-hour').locator('xpath=following-sibling::span[contains(@class,"arrowUp")]').click();
  await picker.locator('.flatpickr-minute').locator('xpath=following-sibling::span[contains(@class,"arrowUp")]').click();
  // Clicking away closes the picker; the field has already lost focus to the picker.
  await form.locator('label[for="dependent"]').click();
  await picker.waitFor({ state: 'hidden', timeout: TIMEOUT });
  const shown = await field.inputValue();
  h.assert(/^\d{2}:\d{2}$/.test(shown), `The ${fieldId} picker left "${shown}" in the field`);
  return shown;
}

async function workflow(s) {
  const { sql, patient } = s;
  const physician = bc.createBillingPhysician(s);
  const codes = createCodes(s);
  bc.makeBcPatient(s);
  bc.registerOwnedBcBillCleanup(s);

  let form;
  let start;
  let end;
  await s.step('the BC bill form opens with the owned physician, fee code and diagnosis', async () => {
    const link = masterRecordLink(s.master, '/billing?billRegion=', 'appointment_no=0&').first();
    h.assert(await link.count() === 1, 'The master record has no Create Invoice link');
    form = await s.popup(s.master, link, 'bc-bill-time-picker');
    await form.waitForLoadState('domcontentloaded');
    await h.assertNotErrorPage(form, 'BC bill form');
    await bc.changeBillFormSelect(form, '#xml_provider', physician.providerNo, 2, 'choosing the billing physician');
    if (await form.locator('#xml_billtype').inputValue() !== 'MSP') {
      // Choosing MSP only shows and hides sections (CheckType); only Private reloads the form (gotoPrivate).
      await form.locator('#xml_billtype').selectOption('MSP');
      h.assert(await form.locator('#xml_billtype').inputValue() === 'MSP', 'The bill type did not change to MSP');
    }
    await form.locator('form[action$="/billing/CA/BC/CreateBilling"] input[name="xml_other1"]').fill(codes.fee);
    await form.locator('#xml_other1_unit').fill('1');
    await form.locator('#jsonDxSearchInput-1').fill(codes.dx);
  });

  await s.step('a start and an end time picked with the mouse reach the hidden fields', async () => {
    start = await pickByMouse(form, 'serviceStartTime');
    const startHidden = await form.locator('#xml_starttime_hr').inputValue() + ':' + await form.locator('#xml_starttime_min').inputValue();
    h.assert(startHidden === start, `The start time shows ${start} but the bill would post "${startHidden}"`);
    end = await pickByMouse(form, 'serviceEndTime');
    const endHidden = await form.locator('#xml_endtime_hr').inputValue() + ':' + await form.locator('#xml_endtime_min').inputValue();
    h.assert(endHidden === end, `The end time shows ${end} but the bill would post "${endHidden}"`);
  });

  await s.step('Continue posts the picked times and Save Bill stores them', async () => {
    const posted = form.waitForRequest(request => request.method() === 'POST'
      && new URL(request.url()).pathname.endsWith('/billing/CA/BC/CreateBilling'), { timeout: TIMEOUT });
    await ui.clickAndAwaitReload(form, form.locator('input[type="submit"][value="Continue"]'), { label: 'Continue', timeout: TIMEOUT });
    const body = new URLSearchParams((await posted).postData() || '');
    const postedTimes = [body.get('xml_starttime_hr'), body.get('xml_starttime_min'), body.get('xml_endtime_hr'), body.get('xml_endtime_min')];
    h.assert(postedTimes.join('') === (start + end).replace(/:/g, ''), `Continue posted ${JSON.stringify(postedTimes)} for ${start} to ${end}`);
    h.assert(await form.locator('form[action$="/billing/CA/BC/SaveBilling"]').count() === 1,
      'Continue did not reach the review (the form may have reported a validation error)');
    await Promise.all([form.waitForEvent('close', { timeout: TIMEOUT }),
      form.locator('form[action$="/billing/CA/BC/SaveBilling"] input[type="submit"][value="Save Bill"]').click({ noWaitAfter: true })]);
    await expectValue(sql, `SELECT CONCAT_WS('|',billing_code,service_start_time,service_end_time) FROM billingmaster WHERE demographic_no=${patient}`,
      [codes.fee, start.replace(':', ''), end.replace(':', '')].join('|'), 'The billingmaster line does not carry the picked times');
  });
}

async function preflight({ sql }) {
  bc.requireBcBillingSchema(sql);
}

if (require.main === module) runWorkflow('billing-bc-time-picker', workflow, { openPatient: true, preflight });
module.exports = { workflow };
