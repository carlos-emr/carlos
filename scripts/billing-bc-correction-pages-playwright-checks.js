#!/usr/bin/env node
/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
/*
 * The BC adjust page (billing/CA/BC/reprocessBill, adjustBill.jsp) and the BC billing correction page
 * (billing/CA/BC/ViewBillingCorrection, billingCorrection.jsp) open for every claim and every invoice
 * number they are given.
 *
 * Both pages read the patient's date of birth as three numbers, so a patient with no date of birth on
 * record failed them with HTTP 500, as in OSCAR 19. The correction page parsed the invoice number itself,
 * so "Correct Another One" (which sends an empty number), no number, a number with spaces or too large
 * for an invoice, and text that is not a number failed it with HTTP 500 as well; and a bill saved without
 * a status or a visit type failed it on its bill type or visit type list.
 *
 * Asserts:
 *   1. the adjust page opens the claim of a patient with no date of birth on record, and shows no date;
 *   2. the correction page opens that claim's invoice (a bill with no status, visit type or clinic
 *      location), with its patient, no date of birth and no bill type chosen;
 *   3. the correction page answers "Correct Another One", no number, a number with no invoice, a number
 *      too large for an invoice and text that is not a number with its empty lookup;
 *   4. last, an invoice number typed with spaces into that lookup and sent with Enter (a form post) opens
 *      the invoice.
 * The pages are opened by the addresses their links use: the Invoice List's Edit link for the adjust
 * page (billing-bc-adjust-bill-code-search follows that link), and the correction page's own lookup and
 * the "Correct Another One" button, which the correction submit page shows. Nothing is saved.
 *
 * Fixtures: the owned FAKE- patient made a BC patient with a FAKE PHN and its date of birth cleared, and
 * one owned open claim of it (lib/bc-billing-fixture.js), its header's status then cleared.
 * registerOwnedBcBillCleanup removes every billing row of the patient and asserts none is left.
 */
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');
const { requireBcBillingSchema, makeBcPatient, registerOwnedBcBillCleanup, seedOwnedBcBill } = require('./lib/bc-billing-fixture');

const TIMEOUT = 30000;
const CORRECTION = '/billing/CA/BC/ViewBillingCorrection';

/** The step labels; one place, so the script and the manifest agree. */
const STEP = {
  adjust: 'the adjust page opens the claim of a patient with no date of birth on record, showing none',
  correction: 'the correction page opens that claim\'s invoice with its patient, no date of birth and no bill type',
  lookup: 'the correction page answers "Correct Another One", no number, no invoice, too large a number and text with its empty lookup',
  enter: 'an invoice number typed with spaces into the empty lookup and sent with Enter opens the invoice',
};

/** Open `appPath` in `page` and check the page arrived whole. */
async function open(s, page, appPath, label) {
  const response = await h.gotoApp(page, s.config.baseUrl, appPath);
  h.assert(response && response.status() === 200, `${label} answered HTTP ${response && response.status()}`);
  await h.assertNotErrorPage(page, label);
}

/** The values the correction page shows for its invoice: the number, the patient and the date of birth. */
async function correctionShows(page) {
  const value = async name => {
    const field = page.locator(`input[name="${name}"]`);
    h.assert(await field.count() === 1, `The correction page has no single ${name} field`);
    return field.inputValue();
  };
  return { lookup: await value('billing_no'), invoice: await value('xml_billing_no'), patient: await value('demo_name'),
    dob: await value('dob') };
}

async function workflow(s) {
  const { sql, patient, marker } = s;
  requireBcBillingSchema(sql);
  makeBcPatient(s);
  registerOwnedBcBillCleanup(s);
  // No date of birth on record: the blank parts a form saves when the date is left empty.
  sql.execute(`UPDATE demographic SET year_of_birth='', month_of_birth='', date_of_birth=''
    WHERE demographic_no=${patient} AND last_name=${h.sqlString(marker)}`);
  h.assert(sql.value(`SELECT CONCAT(IFNULL(year_of_birth,''),IFNULL(month_of_birth,''),IFNULL(date_of_birth,''))
    FROM demographic WHERE demographic_no=${patient}`) === '', 'The owned patient still has a date of birth');
  const claim = seedOwnedBcBill(s, { status: 'O' });
  // A header saved with no status; the adjust page reads the Teleplan line's own status instead.
  sql.execute(`UPDATE billing SET status=NULL WHERE billing_no=${claim.billingNo} AND demographic_no=${patient}`);
  h.assert(sql.value(`SELECT CONCAT(ISNULL(status), ISNULL(visittype), ISNULL(clinic_ref_code)) FROM billing
    WHERE billing_no=${claim.billingNo}`) === '111', 'The owned bill was saved with a status, a visit type or a clinic location');
  const patientName = `${marker},Workflow`;
  const page = await s.context.newPage();

  await s.step(STEP.adjust, async () => {
    await open(s, page, `/billing/CA/BC/reprocessBill?billingmaster_no=${claim.billingmasterNo}&invoiceNo=${claim.billingNo}`,
      'The BC adjust page');
    h.assert(await page.locator(`form[name="reprocessBilling"] input[name="billingmasterNo"][value="${claim.billingmasterNo}"]`).count() === 1,
      'The adjust page is not for the owned claim');
    h.assert(await page.locator('input[name="xml_dob"]').inputValue() === '',
      'The adjust page shows a date of birth for a patient with none on record');
  });

  await s.step(STEP.correction, async () => {
    await open(s, page, `${CORRECTION}?billing_no=${claim.billingNo}`, 'The BC correction page');
    const shown = await correctionShows(page);
    h.assert(shown.invoice === claim.billingNo && shown.lookup === claim.billingNo,
      `The correction page shows invoice ${shown.invoice}, not ${claim.billingNo}`);
    h.assert(shown.patient === patientName, 'The correction page does not show the invoice\'s patient');
    h.assert(shown.dob === '', 'The correction page shows a date of birth for a patient with none on record');
    h.assert(await page.locator('input[name="xml_status"]').inputValue() === ''
      && await page.locator('select[name="status"]').inputValue() === '',
    'The correction page chose a bill type for a bill saved with none');
  });

  await s.step(STEP.lookup, async () => {
    const unknown = sql.value('SELECT COALESCE(MAX(billing_no),0)+100000 FROM billing');
    for (const [label, query] of [
      ['"Correct Another One"', '?billing_no=&submit=Correct+Another+One'],
      ['no number', ''],
      ['a number with no invoice', `?billing_no=${unknown}`],
      ['a number too large for an invoice', '?billing_no=99999999999'],
      ['text that is not a number', '?billing_no=FAKE-invoice'],
    ]) {
      await open(s, page, `${CORRECTION}${query}`, `The BC correction page for ${label}`);
      const shown = await correctionShows(page);
      h.assert(shown.patient === '' && shown.dob === '', `The correction page for ${label} shows a patient`);
    }
  });

  // Last: it posts the lookup form, the one request of the check that is not a GET.
  await s.step(STEP.enter, async () => {
    await open(s, page, `${CORRECTION}?billing_no=&submit=Correct+Another+One`, 'The BC correction lookup');
    const lookup = page.locator('input[name="billing_no"]');
    await lookup.fill(` ${claim.billingNo} `);
    // Both armed before Enter, so neither can be met by the lookup page already there.
    const posted = page.waitForResponse(response => response.request().method() === 'POST'
      && response.request().isNavigationRequest()
      && new URL(response.url()).pathname.endsWith(CORRECTION), { timeout: TIMEOUT });
    const navigated = page.waitForEvent('framenavigated', { predicate: frame => frame === page.mainFrame(), timeout: TIMEOUT })
      .then(() => true, () => false);
    await lookup.press('Enter');
    const response = await posted;
    h.assert(await navigated, 'Enter in the invoice lookup did not load a page');
    h.assert(response.status() === 200, `The invoice lookup answered HTTP ${response.status()}`);
    await page.waitForLoadState('domcontentloaded');
    await h.assertNotErrorPage(page, 'The BC correction page after the lookup');
    const shown = await correctionShows(page);
    h.assert(shown.invoice === claim.billingNo && shown.lookup === claim.billingNo,
      `The lookup opened invoice ${shown.invoice}, not ${claim.billingNo}`);
    h.assert(shown.patient === patientName, 'The lookup did not open the invoice\'s patient');
  });
}

if (require.main === module) runWorkflow('billing-bc-correction-pages', workflow, { openMaster: false });
module.exports = { workflow, STEP };
