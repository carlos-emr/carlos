#!/usr/bin/env node
/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
/*
 * BC delete without an appointment (billing/CA/BC/BillingDeleteNoAppt, the flu report's -B link)
 * decides from the statuses stored on the claim, never from the billCode the request carries (#6880).
 *
 * OSCAR 19 refused only when the posted billCode began with B, so a stale report page or a
 * hand-built post could mark a claim already submitted to MSP (B), or settled (S), as deleted,
 * together with its Teleplan lines. The report never offers the link for those claims, so this
 * check posts the way the link does (a form post with the session's CSRF token), as the Ontario
 * twin's check does (billing-on-correction-delete, #4538). The BC flu report lists only claims with
 * the Ontario flu codes, so no BC claim reaches its link from the browser.
 *
 * Asserts:
 *   1. a GET is refused with 405 (Allow: POST) and changes nothing;
 *   2. a claim whose line is submitted (B) or settled (S), and one whose header and line are both
 *      submitted, are refused with the cannot-delete page for every billCode a post could carry
 *      (their own status, not submitted, deleted, empty and absent) and keep the statuses of their
 *      header and line;
 *   3. an unknown claim number is answered with the error page and changes nothing;
 *   4. last, a claim not yet submitted (O) is deleted when posted as the link posts it: its header
 *      and its line become D.
 * And, on the way, the BC billing report pages: the Billed report (Report ▸ billing report ▸ Billed)
 * and the Unsettled report (reachable by its address only) print the claim's patient name
 * literally, markup-like characters included (they printed it unencoded); the Unsettled report
 * lists a submitted claim made without an appointment (it failed with HTTP 500 on its missing
 * appointment doctor); and the Unsettled, OB and flu reports answer a request without dates with
 * their empty table (they failed with HTTP 500 on the missing dates).
 *
 * Fixtures: the owned FAKE- patient made a BC patient with a FAKE PHN (lib/bc-billing-fixture.js),
 * and four owned claims of it, one header and one Teleplan line each, on a service day picked for
 * this run in 1990-1999. registerOwnedBcBillCleanup removes every billing row of the patient and
 * asserts none is left.
 */
const { randomInt } = require('node:crypto');
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');
const { authenticatedProbe } = require('./lib/authenticated-probe');
const { requireBcBillingSchema, makeBcPatient, registerOwnedBcBillCleanup, seedOwnedBcBill } = require('./lib/bc-billing-fixture');

const ROUTE = '/billing/CA/BC/BillingDeleteNoAppt';
const REPORT_ROUTE = '/billing/CA/BC/ViewBillingReportControl';
const CANNOT_DELETE = 'Sorry, cannot delete billed items.';
const NOT_DELETED = 'Unable to delete billing record.';
const DELETED = 'Successful deletion of a billing record.';

async function workflow(s) {
  requireBcBillingSchema(s.sql);
  makeBcPatient(s);
  registerOwnedBcBillCleanup(s);
  // One day of the 1990s no other check bills on, so the report's day holds only these claims.
  const day = `199${randomInt(0, 10)}-${String(randomInt(1, 13)).padStart(2, '0')}-${String(randomInt(1, 29)).padStart(2, '0')}`;
  const open = seedOwnedBcBill(s, { status: 'O', amount: '31.00', serviceDate: day });
  const submitted = seedOwnedBcBill(s, { status: 'B', amount: '32.00', serviceDate: day });
  const settled = seedOwnedBcBill(s, { status: 'S', amount: '33.00', serviceDate: day });
  // Submitted as Teleplan submission leaves a claim: its header and its line are both B.
  const sent = seedOwnedBcBill(s, { status: 'B', amount: '34.00', serviceDate: day });
  s.sql.execute(`UPDATE billing SET status='B' WHERE billing_no=${sent.billingNo} AND demographic_no=${s.patient}`);
  // Markup-like characters are ordinary name text; a correct page prints them.
  const patientName = `${s.marker},O'Neil & <b>Fixture</b>`;
  s.sql.execute(`UPDATE billing SET demographic_name=${h.sqlString(patientName)}
    WHERE billing_no IN (${open.billingNo},${sent.billingNo}) AND demographic_no=${s.patient}`);
  // HTML-content encoding: & and the angle brackets are escaped, the apostrophe needs none.
  const printedName = `${s.marker},O'Neil &amp; &lt;b&gt;Fixture&lt;/b&gt;`;

  const state = claim => s.sql.value(`SELECT CONCAT_WS('|',
      (SELECT status FROM billing WHERE billing_no=${claim.billingNo}),
      (SELECT GROUP_CONCAT(billingstatus ORDER BY billingmaster_no) FROM billingmaster WHERE billing_no=${claim.billingNo}))`);
  const all = () => [open, submitted, settled, sent].map(state).join(';');
  h.assert(all() === 'O|O;O|B;O|S;B|B', `The owned claims are not in their seeded statuses: ${all()}`);
  const report = params => authenticatedProbe(s, h.appUrl(s.config.baseUrl, REPORT_ROUTE), { params });
  const post = form => authenticatedProbe(s, h.appUrl(s.config.baseUrl, ROUTE), {
    method: 'POST', allowPost: true, mutatingPost: true, form: { hotclick: '0', ...form },
  });

  await s.step('GET is refused and changes nothing', async () => {
    const before = all();
    const response = await authenticatedProbe(s, h.appUrl(s.config.baseUrl, ROUTE), {
      params: { billing_no: open.billingNo, billCode: 'O', hotclick: '0' },
    });
    h.assert(response.status() === 405 && response.headers().allow === 'POST',
      `A GET to ${ROUTE} answered HTTP ${response.status()} instead of 405 with Allow: POST`);
    h.assert(all() === before, 'A refused GET changed a claim');
  });

  await s.step('the Billed report prints the patient name of the claim literally', async () => {
    const response = await report({ reportAction: 'billed', providerview: s.provider, xml_vdate: day, xml_appointment_date: day });
    h.assert(response.status() === 200, `The Billed report answered HTTP ${response.status()}`);
    const html = await response.text();
    h.assert(html.includes(`billing_no=${open.billingNo}&`), 'The Billed report does not list the claim not yet submitted');
    h.assert(html.includes(printedName) && !html.includes('<b>Fixture</b>'),
      'The Billed report does not print the claim\'s patient name literally: the name is printed unencoded');
  });

  await s.step('the Unsettled report lists a submitted claim made without an appointment, its patient name literally', async () => {
    const response = await report({ reportAction: 'unsettled', providerview: s.provider, xml_vdate: day, xml_appointment_date: day });
    h.assert(response.status() === 200, `The Unsettled report answered HTTP ${response.status()}`);
    const html = await response.text();
    h.assert(html.includes(`billing_no=${sent.billingNo}&`) && html.includes('No Appt / INR'),
      'The Unsettled report does not list the submitted claim as one made without an appointment');
    h.assert(html.includes(printedName) && !html.includes('<b>Fixture</b>'),
      'The Unsettled report does not print the claim\'s patient name literally: the name is printed unencoded');
  });

  await s.step('the Unsettled, OB and flu reports answer a request without dates with their empty table', async () => {
    // A provider number no claim has, so the whole date range the reports fall back to lists nothing.
    let nobody;
    do nobody = `9${randomInt(10000000, 100000000)}`;
    while (s.sql.value(`SELECT COUNT(*) FROM billing WHERE provider_no=${h.sqlString(nobody)} OR creator=${h.sqlString(nobody)}`) !== '0');
    for (const [reportAction, empty] of [['unsettled', 'No unbill items'], ['billob', 'No unbill items'],
      ['flu', 'No flu billing items']]) {
      const response = await report({ reportAction, providerview: nobody });
      h.assert(response.status() === 200 && (await response.text()).includes(empty),
        `The ${reportAction} report without dates answered HTTP ${response.status()} without its empty table`);
    }
  });

  await s.step('submitted and settled claims are refused for every billCode and keep their statuses', async () => {
    for (const [label, claim, stored] of [['submitted', submitted, 'B'], ['settled', settled, 'S'],
      ['submitted (header and line)', sent, 'B']]) {
      for (const billCode of [stored, 'O', 'D', '', undefined]) {
        const before = all();
        const posted = billCode === undefined ? 'no billCode' : `billCode=${billCode || '(empty)'}`;
        const form = { billing_no: claim.billingNo };
        if (billCode !== undefined) form.billCode = billCode;
        const response = await post(form);
        h.assert(response.status() === 200 && (await response.text()).includes(CANNOT_DELETE),
          `Deleting the ${label} claim with ${posted} was not refused with the cannot-delete page`);
        h.assert(all() === before, `Deleting the ${label} claim with ${posted} changed a claim`);
      }
    }
  });

  await s.step('an unknown claim number is answered with the error page and changes nothing', async () => {
    const unknown = s.sql.value('SELECT COALESCE(MAX(billing_no),0)+100000 FROM billing');
    const before = all();
    const response = await post({ billing_no: unknown, billCode: 'O' });
    h.assert(response.status() === 200 && (await response.text()).includes(NOT_DELETED),
      'Deleting an unknown claim did not answer with the error page');
    h.assert(all() === before, 'Deleting an unknown claim changed a claim');
  });

  // Last: it deletes the claim the steps above leave alone.
  await s.step('a claim not yet submitted is deleted, header and line', async () => {
    const response = await post({ billing_no: open.billingNo, billCode: 'O' });
    h.assert(response.status() === 200 && (await response.text()).includes(DELETED),
      'Deleting the claim not yet submitted did not answer with the deletion page');
    h.assert(state(open) === 'D|D', `The claim not yet submitted was not deleted: ${state(open)}`);
    h.assert(state(submitted) === 'O|B' && state(settled) === 'O|S' && state(sent) === 'B|B',
      'Deleting one claim changed another');
  });
}

if (require.main === module) runWorkflow('billing-bc-unbill-stored-status', workflow, { openMaster: false });
module.exports = { workflow };
