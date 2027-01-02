#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * BC Bill Status: the status, bill-type and service-date filters of the invoice list.
 *
 * Bill Status (billing/CA/BC/reprocessBill, billStatus.jsp) is where BC staff find a bill to
 * adjust, resubmit or settle. billing-bc-reprocess-bill opens it only to reach one bill; nothing
 * checked that its filters return the right bills. The filter form is a GET back to the same
 * route; the list comes from MSPReconcile.getBills (BillingDaoImpl.findByManyThings).
 *
 * User path: Master record ▸ Billing ▸ Invoice List (Bill Status fixed to the patient), then
 * Administration ▸ Billing ▸ Edit Invoices (the clinic-wide Bill Status, in the Administration frame)
 * ▸ Demographic / status radio / bill-type boxes / service-date window ▸ Create Report. The Invoice
 * List lists every status of its patient by design (billStatus.jsp sets the status to "%" when the
 * patient is fixed), so the filters are checked on the clinic-wide page, narrowed to the owned
 * patient. Asserted, by each owned bill's Edit link: the Invoice List is fixed to the owned patient
 * and lists its three bills; each status lists exactly the owned bill in that status (Not
 * Submitted, Settled, Bill Patient); "All" with Private unticked lists both MSP bills and not the
 * private one; a service-date window that ends before the bills lists none.
 * The page writes nothing; a direct request is never used.
 *
 * Fixtures: three bills (billing + billingmaster) for the workflow's own FAKE patient, made a BC
 * patient: MSP not submitted (O), MSP settled (S) and private bill-patient (P), all dated today.
 * Cleanup deletes every BC billing row of that patient and asserts none is left. BC installs only
 * (billregion=BC); skipped elsewhere.
 */
const h = require('./lib/playwright-harness');
const { resultTable } = require('./lib/results-table');
const ui = require('./lib/playwright-ui');
const { runWorkflow } = require('./lib/workflow-session');
const bc = require('./lib/bc-billing-fixture');


async function workflow(s) {
  bc.makeBcPatient(s);
  bc.registerOwnedBcBillCleanup(s);
  const bills = {
    notSubmitted: bc.seedOwnedBcBill(s, { billingtype: 'MSP', status: 'O', amount: '2.00' }),
    settled: bc.seedOwnedBcBill(s, { billingtype: 'MSP', status: 'S', amount: '31.62' }),
    billPatient: bc.seedOwnedBcBill(s, { billingtype: 'Pri', status: 'P', amount: '45.00' }),
  };

  // Exercise both layouts. Use the real form's successful controls without settling any bills.
  async function checkSorting(page, patientColumn) {
    const table = await resultTable(page);
    const header = table.getByRole('button', { name: 'AMT', exact: true });
    const ids = () => table.evaluate(el => new FormData(el.closest('form')).getAll('billCheck').sort().join(','));
    const amounts = () => table.locator('tbody tr').evaluateAll(rows => {
      const index = rows[0].closest('table').querySelector('th[title="Amount Billed"]').cellIndex;
      return rows.map(row => row.cells[index].dataset.sortValue).join(',');
    });
    const footer = await table.locator('tfoot').innerText();
    h.assert(await table.locator('th[aria-sort], th:first-child a, th:last-child a').count() === 0,
      'Bill Status pre-sorted the list or made a selection/action column sortable');
    h.assert(await table.locator('a[data-on-click="billing.bc.billStatus.setDemographic"]').count() === (patientColumn ? 3 : 0),
      'The patient links do not match the Bill Status layout');
    await table.locator('#checkAll').check();
    h.assert(await ids() === Object.values(bills).map(b => `${b.billingNo}_${b.billingmasterNo}`).sort().join(','),
      'Select All did not include the three owned bills');
    await table.locator(`[name=billCheck][value="${bills.settled.billingNo}_${bills.settled.billingmasterNo}"]`).uncheck();
    const checked = await ids();
    await header.click();
    h.assert(await amounts() === '2.00,31.62,45.00' && await ids() === checked, 'Ascending amounts or checked bills changed');
    await header.press('Space');
    h.assert(await amounts() === '45.00,31.62,2.00' && await ids() === checked, 'Descending amounts or checked bills changed');
    h.assert(await table.locator('tfoot').innerText() === footer, 'Sorting changed the count or totals');
    await table.locator('#checkAll').uncheck();
  }

  // Which owned bills the current list shows, by their Edit links (one per billingmaster line).
  async function listed(page) {
    const shown = [];
    for (const [name, { billingmasterNo }] of Object.entries(bills)) {
      if (await page.locator(`a[href*="billingmaster_no=${billingmasterNo}&"]`).count() > 0) shown.push(name);
    }
    return shown.sort().join(',');
  }

  await s.step('Invoice List opens Bill Status fixed to the owned patient, listing its three bills', async () => {
    const invoices = await bc.openBillStatus(s, ui);
    const patientBox = invoices.locator('form[name="serviceform"] input[name="demographicNo"]');
    h.assert(await patientBox.inputValue() === String(s.patient), 'Bill Status is not filtered to the owned patient');
    h.assert(await patientBox.getAttribute('readonly') !== null, 'The patient filter of an Invoice List can be changed');
    const shown = await listed(invoices);
    h.assert(shown === 'billPatient,notSubmitted,settled', `The Invoice List listed [${shown}] instead of the three owned bills`);
    await checkSorting(invoices, false);
    await invoices.close();
  });

  let clinic;
  await s.step('Administration ▸ Billing ▸ Edit Invoices opens the clinic-wide Bill Status', async () => {
    clinic = await bc.openClinicBillStatus(s);
    h.assert(await clinic.frame.locator('form[name="serviceform"] input[name="demographicNo"]').getAttribute('readonly') === null,
      'The clinic-wide Bill Status has no editable Demographic filter');
  });
  const report = options => bc.reportClinicBillStatus(clinic, { demographicNo: s.patient, ...options });
  const status = { locator: selector => clinic.frame.locator(selector) };

  for (const [label, statusCode, expected] of [
    ['Not Submitted', 'O', 'notSubmitted'],
    ['Settled', 'S', 'settled'],
    ['Bill Patient', 'P', 'billPatient'],
  ]) {
    await s.step(`status ${label} lists exactly the owned bill in that status`, async () => {
      await report({ status: statusCode });
      const shown = await listed(status);
      h.assert(shown === expected, `Status ${label} listed [${shown}] instead of [${expected}]`);
    });
  }

  await s.step('All with Private unticked lists both MSP bills and not the private one', async () => {
    await report({ status: '%', showPrivate: false });
    const shown = await listed(status);
    h.assert(shown === 'notSubmitted,settled', `All without Private listed [${shown}] instead of [notSubmitted,settled]`);
  });

  await s.step('All with every type lists the three owned bills', async () => {
    await report({ status: '%' });
    const shown = await listed(status);
    h.assert(shown === 'billPatient,notSubmitted,settled', `All listed [${shown}] instead of all three owned bills`);
    await checkSorting(status, true);
  });

  await s.step('a service-date window that ends before the bills lists none of them', async () => {
    await report({ status: '%', from: '2000-01-01', to: '2000-12-31' });
    const shown = await listed(status);
    h.assert(shown === '', `A window in 2000 listed [${shown}]`);
    await status.locator('#resultsTable th[title="Amount Billed"] .table-sort').click();
    h.assert((await status.locator('#resultsTable tbody').innerText()).trim() === 'No bills', 'Lost the empty result');
  });
}

async function preflight({ sql }) {
  bc.requireBcBillingSchema(sql);
}

if (require.main === module) runWorkflow('billing-bc-bill-status-filters', workflow, { openPatient: true, preflight });
module.exports = { workflow };
