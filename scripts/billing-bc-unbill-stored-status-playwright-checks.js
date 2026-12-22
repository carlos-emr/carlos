#!/usr/bin/env node
/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 *   2. a claim whose line is submitted (B) or settled (S), one whose header and line are both
 *      submitted, and one whose line carries each status MSP's remittance or a private payment
 *      leaves on it (held Z, paid with an explanation E, changed by the data centre C, paid private
 *      A on a private bill) are refused with the cannot-delete page for every billCode a post could
 *      carry (their own status, not submitted, deleted, empty and absent) and keep the statuses of
 *      their header and line (before #6880's fix only B and S were refused, so a held or paid claim
 *      could be deleted);
 *   3. a private bill paid in part, whose header and line stay bill patient (P) until it is paid in
 *      full, is refused with the payment's own cannot-delete heading and keeps its statuses and its
 *      payment: the payment report leaves deleted lines out, so the money received on it would drop
 *      out of the clinic's books (OSCAR 19 deleted it);
 *   4. an unknown claim number is answered with the error page and changes nothing;
 *   5. a private bill whose payment was refunded, leaving only an internal adjustment and a zero
 *      archive row, is deleted, header and line: what is left on it is no money received;
 *   6. last, a claim not yet submitted (O) is deleted when posted as the link posts it: its header
 *      and its line become D.
 * And, on the way, the BC billing report pages: the Billed report (Report ▸ billing report ▸ Billed)
 * and the Unsettled report (reachable by its address only) print the claim's patient name
 * literally, markup-like characters included (they printed it unencoded); the Unsettled report
 * lists a submitted claim made without an appointment (it failed with HTTP 500 on its missing
 * appointment doctor); and the Unsettled, OB and flu reports answer a request without dates with
 * their empty table (they failed with HTTP 500 on the missing dates).
 *
 * Fixtures: the owned FAKE- patient made a BC patient with a FAKE PHN (lib/bc-billing-fixture.js),
 * and ten owned claims of it, one header and one Teleplan line each, on a service day picked for
 * this run in 1990-1999, two of them private bills with payment history rows written as Receive
 * Payment writes them. registerOwnedBcBillCleanup removes every billing row of the patient, the
 * payment history included, and asserts none is left.
 */
const { randomInt } = require('node:crypto');
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');
const { authenticatedProbe } = require('./lib/authenticated-probe');
const { requireBcBillingSchema, makeBcPatient, registerOwnedBcBillCleanup, seedOwnedBcBill } = require('./lib/bc-billing-fixture');

const ROUTE = '/billing/CA/BC/BillingDeleteNoAppt';
const REPORT_ROUTE = '/billing/CA/BC/ViewBillingReportControl';
const CANNOT_DELETE = 'Sorry, cannot delete billed items.';
const PAYMENT_RECORDED = 'Sorry, cannot delete a bill that has a payment recorded on it.';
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
  // What the remittance leaves on a line (held, paid with an explanation, changed by the data
  // centre), and a private bill paid in full (its header stays P, its line becomes A).
  const held = seedOwnedBcBill(s, { status: 'Z', amount: '35.00', serviceDate: day });
  const explained = seedOwnedBcBill(s, { status: 'E', amount: '36.00', serviceDate: day });
  const changed = seedOwnedBcBill(s, { status: 'C', amount: '37.00', serviceDate: day });
  const paidPrivate = seedOwnedBcBill(s, { billingtype: 'Pri', status: 'A', amount: '38.00', serviceDate: day });
  // Private bills keep the bill-patient status until they are paid in full. One is paid in part;
  // the other's payment was refunded, and an internal adjustment and a status archive (amount
  // received zero) are all that is left on it. Payment type 1 is cash; 10 is the adjustment.
  const partPaid = seedOwnedBcBill(s, { billingtype: 'Pri', status: 'P', amount: '39.00', serviceDate: day });
  const refunded = seedOwnedBcBill(s, { billingtype: 'Pri', status: 'P', amount: '40.00', serviceDate: day });
  const history = (claim, received, type) => s.sql.execute(`INSERT INTO billing_history (billingmaster_no,
      billingstatus,creation_date,practitioner_no,billingtype,seqNum,amount,amount_received,payment_type_id,
      payee_practitioner_no) VALUES (${claim.billingmasterNo},'P',NOW(),'','Pri','','0.00',${h.sqlString(received)},${type},0)`);
  history(partPaid, '10.0', 1);
  history(refunded, '10.0', 1);
  history(refunded, '-10.0', 1);
  history(refunded, '5.0', 10);
  history(refunded, '0.0', 9);
  const payments = claim => s.sql.value(`SELECT COUNT(*) FROM billing_history WHERE billingmaster_no=${claim.billingmasterNo}`);
  // Markup-like characters are ordinary name text; a correct page prints them.
  const patientName = `${s.marker},O'Neil & <b>Fixture</b>`;
  s.sql.execute(`UPDATE billing SET demographic_name=${h.sqlString(patientName)}
    WHERE billing_no IN (${open.billingNo},${sent.billingNo}) AND demographic_no=${s.patient}`);
  // HTML-content encoding: & and the angle brackets are escaped, the apostrophe needs none.
  const printedName = `${s.marker},O'Neil &amp; &lt;b&gt;Fixture&lt;/b&gt;`;

  const state = claim => s.sql.value(`SELECT CONCAT_WS('|',
      (SELECT status FROM billing WHERE billing_no=${claim.billingNo}),
      (SELECT GROUP_CONCAT(billingstatus ORDER BY billingmaster_no) FROM billingmaster WHERE billing_no=${claim.billingNo}))`);
  const claims = [open, submitted, settled, sent, held, explained, changed, paidPrivate, partPaid, refunded];
  const all = () => claims.map(state).join(';');
  const seeded = 'O|O;O|B;O|S;B|B;O|Z;O|E;O|C;P|A;P|P;P|P';
  h.assert(all() === seeded, `The owned claims are not in their seeded statuses: ${all()}`);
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

  await s.step('submitted, settled, held and paid claims are refused for every billCode and keep their statuses', async () => {
    for (const [label, claim, stored] of [['submitted', submitted, 'B'], ['settled', settled, 'S'],
      ['submitted (header and line)', sent, 'B'], ['held by MSP', held, 'Z'], ['paid with an explanation', explained, 'E'],
      ['changed by the data centre', changed, 'C'], ['paid private', paidPrivate, 'A']]) {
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

  await s.step('a private bill paid in part is refused with the payment\'s heading and keeps its statuses and payment', async () => {
    for (const billCode of ['P', 'O', undefined]) {
      const before = all();
      const posted = billCode === undefined ? 'no billCode' : `billCode=${billCode}`;
      const form = { billing_no: partPaid.billingNo };
      if (billCode !== undefined) form.billCode = billCode;
      const response = await post(form);
      const html = await response.text();
      h.assert(response.status() === 200 && html.includes(PAYMENT_RECORDED) && !html.includes(CANNOT_DELETE),
        `Deleting the part-paid private bill with ${posted} was not refused with the payment's cannot-delete heading`);
      h.assert(all() === before, `Deleting the part-paid private bill with ${posted} changed a claim`);
      h.assert(payments(partPaid) === '1', `Deleting the part-paid private bill with ${posted} changed its payment history`);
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

  // Both of the last two delete a claim the steps above leave alone: the refunded private bill (the
  // last claim of the list), then the claim not yet submitted (the first).
  const refundedDeleted = seeded.replace(/;P\|P$/, ';D|D');
  await s.step('a private bill whose payment was refunded is deleted, header and line', async () => {
    const response = await post({ billing_no: refunded.billingNo, billCode: 'P' });
    h.assert(response.status() === 200 && (await response.text()).includes(DELETED),
      'Deleting the private bill whose payment was refunded did not answer with the deletion page');
    h.assert(state(refunded) === 'D|D', `The private bill whose payment was refunded was not deleted: ${state(refunded)}`);
    h.assert(all() === refundedDeleted, `Deleting one claim changed another: ${all()}`);
  });

  await s.step('a claim not yet submitted is deleted, header and line', async () => {
    const response = await post({ billing_no: open.billingNo, billCode: 'O' });
    h.assert(response.status() === 200 && (await response.text()).includes(DELETED),
      'Deleting the claim not yet submitted did not answer with the deletion page');
    h.assert(state(open) === 'D|D', `The claim not yet submitted was not deleted: ${state(open)}`);
    h.assert(all() === refundedDeleted.replace(/^O\|O;/, 'D|D;'), `Deleting one claim changed another: ${all()}`);
  });
}

if (require.main === module) runWorkflow('billing-bc-unbill-stored-status', workflow, { openMaster: false });
module.exports = { workflow };
