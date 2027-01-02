#!/usr/bin/env node
/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
/*
 * The BC adjust page (billing/CA/BC/reprocessBill, adjustBill.jsp) opens for the claim of a patient
 * with no date of birth on record.
 *
 * The page read the patient's date of birth as three numbers, so a patient with no date of birth on
 * record failed it with HTTP 500, as in OSCAR 19.
 *
 * Asserts:
 *   1. the adjust page opens the claim of a patient with no date of birth on record, and shows no date.
 * The page is opened by the address its link uses: the Invoice List's Edit link for the adjust page
 * (billing-bc-adjust-bill-code-search follows that link). Nothing is saved.
 *
 * Fixtures: the owned FAKE- patient made a BC patient with a FAKE PHN and its date of birth cleared, and
 * one owned open claim of it (lib/bc-billing-fixture.js), its header's status then cleared.
 * registerOwnedBcBillCleanup removes every billing row of the patient and asserts none is left.
 */
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');
const { requireBcBillingSchema, makeBcPatient, registerOwnedBcBillCleanup, seedOwnedBcBill } = require('./lib/bc-billing-fixture');

/** The step labels; one place, so the script and the manifest agree. */
const STEP = {
  adjust: 'the adjust page opens the claim of a patient with no date of birth on record, showing none',
};

/** Open `appPath` in `page` and check the page arrived whole. */
async function open(s, page, appPath, label) {
  const response = await h.gotoApp(page, s.config.baseUrl, appPath);
  h.assert(response && response.status() === 200, `${label} answered HTTP ${response && response.status()}`);
  await h.assertNotErrorPage(page, label);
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
  const page = await s.context.newPage();

  await s.step(STEP.adjust, async () => {
    await open(s, page, `/billing/CA/BC/reprocessBill?billingmaster_no=${claim.billingmasterNo}&invoiceNo=${claim.billingNo}`,
      'The BC adjust page');
    h.assert(await page.locator(`form[name="reprocessBilling"] input[name="billingmasterNo"][value="${claim.billingmasterNo}"]`).count() === 1,
      'The adjust page is not for the owned claim');
    h.assert(await page.locator('input[name="xml_dob"]').inputValue() === '',
      'The adjust page shows a date of birth for a patient with none on record');
  });
}

if (require.main === module) runWorkflow('billing-bc-correction-pages', workflow, { openMaster: false });
module.exports = { workflow, STEP };
