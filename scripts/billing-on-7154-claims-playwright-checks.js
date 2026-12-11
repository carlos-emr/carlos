#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later. */
/** Installed Ontario claim, correction, batch and INR checks for #7154. @since 2026-12-10 */
'use strict';

const fs = require('node:fs');
const path = require('node:path');
const {
  randomInt
} = require('node:crypto');
const h = require('./lib/playwright-harness');
const {
  trackInrBillingReceipts, registerInrCleanup, INR_SOURCE_WITHOUT_RECEIPTS, RECEIPT_TYPE
} = require('./lib/inr-billing-receipts');
const {
  runWorkflow
} = require('./lib/workflow-session');
const {
  stepRunner,
  check
} = require('./lib/billing-on-step-runner');
const {
  openOntarioBillForm
} = require('./lib/billing-on-bill-form');
const {
  openHistory,
  openCorrection,
  seedOwnedBill,
  awaitResponse
} = require('./billing-on-invoice-third-party-playwright-checks');
const {
  createBillingFixture,
  openAdministration,
  openAdminFrame
} = require('./billing-on-ohip-simulation-report-playwright-checks');
const {
  pickServiceDate,
  fillBill
} = require('./billing-on-hospital-shortcut-playwright-checks');
const {
  generateProviderDisk,
  checkedDiskDirectory
} = require('./billing-on-group-disk-zero-total-playwright-checks');
const {
  retireOwnedFile
} = require('./lib/owned-file-retirement');
const {
  diskOutputs
} = require('./billing-on-issue-7141-playwright-checks');
const { withOwnedBillingRosterProvider } = require('./billing-on-7154-setup-playwright-checks');
const NAME = 'billing-on-7154-claims';
const CODE = 'A007A';
const DX = '250';
const DAY = '2003-02-05';
const INR_CORRECTED_DAY = '2003-02-06';
const CORRECTION = '/billing/CA/ON/UpdateBillingONCorrection';
const INR_REPORT = '/billing/CA/ON/ViewInrReportINR?provider_no=all';
const money = value => Number(value).toFixed(2);
const text = async target => (await target.locator('body').innerText()).replace(/\s+/g, ' ');
const field = (page, name) => page.locator(`[name="${name}"]`);
const clickSave = page => page.locator('input[type="submit"][value="Save"]').click({
  noWaitAfter: true
});
const syntheticDate = () => new Date().toISOString().slice(0, 10);
const validId = s => /^[1-9]\d*$/.test(String(s));
function ownedBill(s, count = 1, {
  fee = '10.00',
  units = '1',
  status = 'P',
  payProgram = 'PAT'
} = {}) {
  const bill = seedOwnedBill(s, {
    date: syntheticDate(),
    payProgram,
    status,
    code: CODE,
    fee,
    dx: DX
  });
  const {
    sql
  } = s;
  sql.execute("UPDATE billing_on_item SET status='O',ser_num=? WHERE id=? AND ch1_id=?", [units, bill.itemId, bill.headerId]);
  const ids = [bill.itemId];
  for (let index = 1; index < count; index++) {
    ids.push(h.insertId(sql, `INSERT INTO billing_on_item
      (ch1_id,transc_id,rec_id,service_code,fee,ser_num,service_date,dx,dx1,dx2,status)
      SELECT ch1_id,transc_id,rec_id,service_code,fee,ser_num,service_date,dx,dx1,dx2,status
      FROM billing_on_item WHERE id=? AND ch1_id=?`, 'Owned correction item', [bill.itemId, bill.headerId]));
  }
  sql.execute('UPDATE billing_on_cheader1 SET total=? WHERE id=? AND demographic_no=?', [money(Number(fee) * count), bill.headerId, s.patient]);
  return {
    ...bill,
    ids
  };
}
function billState(s, id) {
  return {
    header: s.sql.rows('SELECT status,total,paid,comment1 FROM billing_on_cheader1 WHERE id=? AND demographic_no=?', [id, s.patient]),
    items: s.sql.rows('SELECT id,status,ser_num,fee FROM billing_on_item WHERE ch1_id=? ORDER BY id', [id]),
    payments: s.sql.rows('SELECT payment_id,total_payment FROM billing_on_payment WHERE billing_no=? ORDER BY payment_id', [id])
  };
}
async function correction(s, bill) {
  const history = s.context.pages().find(p => !p.isClosed() && /\/ViewBillingONHistory(?:[?#]|$)/.test(p.url())) || (await openHistory(s));
  // The table pages older invoices. Use its own filter only when this owned bill is not on the visible page.
  const invoice = history.locator(`#billingHistoryTable tbody a[onclick*="ViewBillingONDisplay?billing_no=${bill.headerId}'"]`);
  const search = history.locator('input[type=search][aria-controls="billingHistoryTable"]');
  await search.waitFor({state: 'visible'});
  if (!await invoice.first().isVisible()) {
    await search.fill(String(bill.headerId));
  }
  return openCorrection(s, history, bill.headerId);
}
function refusalMarks(s) {
  return {
    http: s.recorder.badResponses.length,
    console: s.recorder.consoleIssues.length
  };
}

// Browser 409 documents also generate a resource-load console signal. Qualify both signals by this
// response's URL, status and new recorder range. All other evidence remains for the strict recorder.
function accountForRefusal(s, response, marks) {
  const url = response.url();
  const removeOne = (entries, from, matches) => {
    const found = entries.findIndex((entry, i) => i >= from && matches(entry));
    if (found !== -1) entries.splice(found, 1);
  };
  removeOne(s.recorder.badResponses, marks.http, e => e.url === url && e.method === 'POST' && e.status === 409 && e.resourceType === 'document');
  removeOne(s.recorder.consoleIssues, marks.console, e => e.location?.url === url && /Failed to load resource.*409/i.test(e.text));
}
async function correctionPost(s, page) {
  const marks = refusalMarks(s);
  const [response] = await Promise.all([awaitResponse(s.context, CORRECTION), clickSave(page)]);
  if (response.status() === 409 && (await response.text()).includes('Bill not saved')) {
    accountForRefusal(s, response, marks);
  }
  return response;
}
async function settlement(s) {
  const unpaid = ownedBill(s, 1, {
    fee: '100.00',
    units: '2'
  });
  const underpaid = ownedBill(s, 1, {
    fee: '100.00'
  });
  const page = await correction(s, unpaid);
  await field(page, 'billingunit0').fill('3');
  await field(page, 'status').selectOption('S');
  const first = await correctionPost(s, page);
  const paid = billState(s, unpaid.headerId);
  const firstCorrect = first.status() === 200 && paid.header.length === 1 && paid.header[0][0] === 'S' && money(paid.header[0][1]) === '150.00' && money(paid.header[0][2]) === '150.00' && paid.payments.length === 1 && money(paid.payments[0][1]) === '150.00';
  s.sql.execute(`INSERT INTO billing_on_payment (billing_no,pay_date,creator,paymentTypeId,total_payment,total_discount,total_refund,total_credit)
    VALUES (?,NOW(),?,0,80.00,0,0,0)`, [underpaid.headerId, s.provider]);
  s.sql.execute('UPDATE billing_on_cheader1 SET paid=80.00 WHERE id=? AND demographic_no=?', [underpaid.headerId, s.patient]);
  const before = billState(s, underpaid.headerId);
  const secondPage = await correction(s, underpaid);
  await field(secondPage, 'billingamount0').fill('60.00');
  await field(secondPage, 'status').selectOption('S');
  const second = await correctionPost(s, secondPage);
  const refused = second.status() === 409 && (await second.text()).includes('This bill cannot be settled') && JSON.stringify(before) === JSON.stringify(billState(s, underpaid.headerId));
  check(firstCorrect && refused, firstCorrect ? 'Overpaid correction was saved or not visibly refused' : 'Settlement did not record the corrected 150.00 payment and header balance');
}
async function duplicateLines(s) {
  const bill = ownedBill(s, 3);
  s.sql.execute("UPDATE billing_on_item SET status='D' WHERE id=? AND ch1_id=?", [bill.ids[2], bill.headerId]);
  s.sql.execute('UPDATE billing_on_cheader1 SET total=20.00 WHERE id=?', [bill.headerId]);
  const page = await correction(s, bill);
  await field(page, 'billingamount1').fill('13.00');
  const saved = await correctionPost(s, page);
  const state = billState(s, bill.headerId);
  const distinct = saved.status() === 200 && state.items.length === 3 && state.items.every(([id, status,, fee], i) => id === bill.ids[i] && status === ['O', 'O', 'D'][i] && money(fee) === ['10.00', '13.00', '10.00'][i]);
  const expired = ownCodes(s, [{
    value: '7.00',
    percentage: '',
    expired: true
  }])[0];
  const again = await correction(s, bill);
  await field(again, 'servicecode1').fill(expired);
  await field(again, 'billingamount1').fill('');
  const refused = await correctionPost(s, again);
  const after = billState(s, bill.headerId);
  check(distinct, 'Saving one duplicate line changed its sibling, resurrected a deleted line or changed the IDs');
  check(refused.status() === 409 && /fee.*unavailable|no.*fee|cannot be priced/i.test(await refused.text()) && JSON.stringify(state) === JSON.stringify(after), 'A terminated code with a blank amount was not visibly refused unchanged');
}
async function lateRow(s) {
  const bill = ownedBill(s, 8);
  const page = await correction(s, bill);
  const before = billState(s, bill.headerId);
  const errors = [];
  page.on('pageerror', error => {
    // Error messages and custom names may contain form contents. Keep only standard classes.
    errors.push(['TypeError', 'ReferenceError', 'RangeError', 'SyntaxError'].includes(error.name) ? error.name : 'Error');
  });
  const status = field(page, 'status');
  const billTo = page.locator('#billTo');
  await status.selectOption('O');
  const openDisabled = await billTo.isDisabled();
  await status.selectOption('P');
  const thirdPartyEnabled = await billTo.isEnabled();
  const target = field(page, 'billingamount6');
  await target.evaluate(input => {
    // Change the field without first firing its separate onchange validation. A native form
    // submit event here proves the Save button accepted the bad row. Keep invalid fees local.
    input.value = 'wrong';
    input.form.addEventListener('submit', event => {
      input.form.dataset.invalidFeeSubmitted = 'yes';
      event.preventDefault();
    }, {once: true});
  });
  const dialogs = await h.withExpectedDialogs(page, () => clickSave(page));
  const [focus, submitted] = await target.evaluate(input => [document.activeElement === input, input.form.dataset.invalidFeeSubmitted === 'yes']);
  const identified = dialogs.some(dialog => dialog.text.includes('Item value must be numeric')) && focus;
  check(openDisabled && thirdPartyEnabled && identified && !errors.length && !submitted,
    `Third-party correction: Bill-To disabled for O ${openDisabled}, enabled for P ${thirdPartyEnabled}, row seven numeric alert/focus ${identified}, script errors ${errors.join(',') || 'none'}, invalid form accepted ${submitted}`);
  check(JSON.stringify(before) === JSON.stringify(billState(s, bill.headerId)), 'Invalid row seven changed the bill');
}
async function staleCorrection(s) {
  const bill = ownedBill(s);
  const first = await correction(s, bill);
  const second = await s.context.newPage();
  h.wireStrictPage(second, '7154-second-correction', s.recorder);
  const target = new URL(first.url());
  check(target.pathname.endsWith('/BillingONCorrection') && target.searchParams.get('billing_no') === String(bill.headerId), 'First tab did not open the owned correction URL');
  await second.goto(target.href);
  check((await field(second, 'xml_billing_no').inputValue()) === bill.headerId, 'Second tab did not open same bill');
  const firstEdit = `${s.marker} first edit`;
  await field(first, 'comment').fill(firstEdit);
  const body = await first.locator('form').filter({
    has: field(first, 'comment')
  }).evaluate(form => {
    const fields = new URLSearchParams(new FormData(form));
    fields.set('submit', 'Save');
    return fields.toString();
  });
  const response = await correctionPost(s, first);
  await field(second, 'comment').fill(`${s.marker} second edit`);
  const rejected = await correctionPost(s, second);
  const replay = await s.context.request.post(response.url(), {
    headers: {
      'Content-Type': 'application/x-www-form-urlencoded'
    },
    data: body,
    failOnStatusCode: false
  });
  const isStale = async result => result.status() === 409 && /changed|older|stale/i.test(await result.text());
  check(response.status() === 200 && (await isStale(rejected)) && (await isStale(replay)) && billState(s, bill.headerId).header[0][3] === firstEdit, 'Two-tab or repeated correction overwrote the committed first edit');
}
async function billEditor(s) {
  const {
    page
  } = await openOntarioBillForm(s, NAME);
  const provider = field(page, 'xml_provider');
  if (!(await provider.inputValue()) || (await provider.inputValue()) === '000000') {
    const offered = await provider.locator('option').evaluateAll(es => es.map(e => e.value).find(v => v && v !== '000000'));
    check(offered, 'No billable provider offered in the native bill form');
    await provider.selectOption(offered);
  }
  await field(page, 'serviceCode0').fill(CODE);
  await field(page, 'serviceUnit0').fill('1');
  await field(page, 'dxCode').fill(DX);
  return page;
}
async function next(page) {
  return h.withExpectedDialogs(page, () => page.locator('input[type="submit"][name="submit"]').click());
}
async function units(s) {
  const observations = [];
  for (const unit of ['1.5', '0', '100', '99']) {
    const page = await billEditor(s);
    await field(page, 'serviceUnit0').fill(unit);
    const dialogs = await next(page);
    if (!dialogs.length) {
      // Next replaces the document. Wait for either rendered outcome even while it has no body.
      await field(page, 'xserviceUnit_0').or(page.getByText(/whole number from 1 to 99/i)).first()
        .waitFor({state: 'attached', timeout: 10000});
    }
    const body = await text(page);
    const reason = dialogs.some(d => /unit|services.*1.*99/i.test(d.text)) || /whole number from 1 to 99/i.test(body);
    const review = (await field(page, 'xserviceUnit_0').count()) === 1 && (await field(page, 'xserviceUnit_0').inputValue()) === unit;
    observations.push({unit, reason, review, pass: unit === '99' ? review : reason && !review});
    await page.close();
  }
  check(observations.every(row => row.pass), 'Ministry units out of expectation: ' + observations.filter(row => !row.pass).map(({unit, reason, review}) => `${unit} (refusal ${reason}, accepted ${review})`).join(', '));
}
function ownCodes(s, specs) {
  return specs.map(spec => {
    let code;
    for (let i = 0; i < 40; i++) {
      const candidate = `Z${String(randomInt(100, 1000))}A`;
      if (s.sql.value('SELECT COUNT(*) FROM billingservice WHERE service_code=?', [candidate]) === '0') {
        code = candidate;
        break;
      }
    }
    check(code, 'No unused owned Ontario service code available');
    s.cleanup(() => {
      s.sql.execute('DELETE FROM billingservice WHERE service_code=? AND description=?', [code, s.marker]);
      check(s.sql.value('SELECT COUNT(*) FROM billingservice WHERE service_code=? AND description=?', [code, s.marker]) === '0', 'Owned fee remained');
    });
    s.sql.execute(`INSERT INTO billingservice (service_code,description,value,billingservice_date,region,termination_date,percentage)
      VALUES (?,?,?,'2000-01-01','ON',?,?)`, [code, s.marker, spec.value, spec.expired ? '2000-02-01' : '2099-12-31', spec.percentage]);
    return code;
  });
}
async function premiumAmounts(s) {
  const [base, premium] = ownCodes(s, [{
    value: '10.05',
    percentage: ''
  }, {
    value: '.00',
    percentage: '0.10'
  }]);
  const page = await billEditor(s);
  await field(page, 'serviceCode0').fill(base);
  await field(page, 'serviceCode1').fill(premium);
  await field(page, 'serviceUnit1').fill('1');
  await next(page);
  const item = page.locator(`input[name^="xserviceCode_"][value="${premium}"]`);
  await item.waitFor({state: 'attached'});
  const index = (await item.getAttribute('name')).split('_').pop();
  const contribution = page.locator(`input[type=checkbox][name="percCode_${index}"]`);
  check(await contribution.count() === 1 && Number(await contribution.inputValue()) === 1.005, 'Review did not offer the expected 1.0050 base contribution');
  await contribution.check();
  const subtotal = await field(page, `percCodeSubtotal_${index}`).inputValue();
  const grandTotal = await field(page, 'total').inputValue();
  return {subtotal, grandTotal};
}
// The two distinct acceptance assertions use the same qualifying review and exact contribution.
const reviewedPremiums = new WeakMap();
async function premiums(s, total) {
  if (!reviewedPremiums.has(s)) reviewedPremiums.set(s, await premiumAmounts(s));
  const {subtotal, grandTotal} = reviewedPremiums.get(s);
  check(total ? grandTotal === '11.06' : subtotal === '1.01', total ? `The review total was ${grandTotal}, expected 11.06` : `The review rounded 1.0050 to ${subtotal}, expected 1.01`);
}
async function icons(s) {
  const {
    page
  } = await openOntarioBillForm(s, NAME);
  const row = page.locator('tr').filter({
    has: page.locator('.fa-money-bill')
  });
  const link = row.getByRole('link', {
    name: 'Edit',
    exact: true
  });
  check((await row.count()) === 1 && (await row.locator('.fa-circle-question').count()) === 0 && (await link.locator('.fa-pen-to-square').count()) === 1, 'The billing help icon remains or the pen is outside the Edit link');
}
async function frameNavigation(page, frame, action) {
  const navigated = page.waitForEvent('framenavigated', {
    predicate: f => f === frame,
    timeout: 30000
  });
  navigated.catch(() => {});
  await action();
  await navigated;
  await frame.waitForLoadState('domcontentloaded');
}
function unusedProviderNo(sql) {
  for (let attempt = 0; attempt < 20; attempt++) {
    const candidate = String(randomInt(800000, 900000));
    if (sql.value(`SELECT (SELECT COUNT(*) FROM provider WHERE provider_no=?)
      + (SELECT COUNT(*) FROM providersite WHERE provider_no=?)
      + (SELECT COUNT(*) FROM billing_on_cheader1 WHERE provider_no=?)
      + (SELECT COUNT(*) FROM batch_billing WHERE billing_provider_no=?)`, Array(4).fill(candidate)) === '0') return candidate;
  }
  throw new Error('No unused provider number was found');
}
function cleanupBatch(sql, {
  providerNo,
  marker,
  tag,
  demos,
  suffixes
}) {
  const names = suffixes.map(suffix => `${marker}-${tag}${suffix}`);
  // A committed INSERT can lose its reply. Recover by the same run-unique marker, never by a sentinel ID.
  const patients = new Map(demos.map((demo, i) => [String(demo), names[i]]));
  for (const [demo, name] of sql.rows('SELECT demographic_no,last_name FROM demographic WHERE last_name IN (' + names.map(() => '?').join(',') + ')', names)) {
    patients.set(demo, name);
  }
  const ownsProvider = sql.value('SELECT COUNT(*) FROM provider WHERE provider_no=? AND last_name=? AND first_name=?', [providerNo, marker, `Batch ${tag}`]) === '1';
  const statements = [];
  const remove = (query, ...parameters) => statements.push({
    query,
    parameters
  });
  const headers = [];
  for (const [demo, name] of patients) {
    check(validId(demo), 'Invalid batch patient ID');
    const patient = sql.rows('SELECT last_name FROM demographic WHERE demographic_no=?', [demo]);
    check(!patient.length || patient[0][0] === name, 'Batch patient ownership changed');
    check(ownsProvider, 'Batch provider ownership changed');
    for (const [header] of sql.rows('SELECT id FROM billing_on_cheader1 WHERE demographic_no=? AND provider_no=?', [demo, providerNo])) {
      headers.push(header);
      for (const [table, column] of [['billing_on_transaction', 'ch1_id'], ['billing_on_ext', 'billing_no'], ['billing_on_item', 'ch1_id']]) {
        remove(`DELETE FROM ${table} WHERE ${column}=?`, header);
      }
      remove('DELETE FROM billing_on_cheader1 WHERE id=? AND demographic_no=? AND provider_no=?', header, demo, providerNo);
    }
    remove('DELETE FROM batch_billing WHERE demographic_no=? AND billing_provider_no=?', demo, providerNo);
    remove('DELETE FROM demographicArchive WHERE demographic_no=? AND last_name=?', demo, name);
    remove('DELETE FROM demographic WHERE demographic_no=? AND last_name=?', demo, name);
  }
  if (ownsProvider) {
    remove('DELETE FROM providersite WHERE provider_no=?', providerNo);
    remove('DELETE FROM provider WHERE provider_no=? AND last_name=? AND first_name=?', providerNo, marker, `Batch ${tag}`);
  }
  if (statements.length) sql.transaction(statements);
  for (const header of headers) {
    check(sql.value(`SELECT (SELECT COUNT(*) FROM billing_on_transaction WHERE ch1_id=?)
      + (SELECT COUNT(*) FROM billing_on_ext WHERE billing_no=?) + (SELECT COUNT(*) FROM billing_on_item WHERE ch1_id=?)`, [header, header, header]) === '0', 'Batch claim children remain');
  }
  for (const [demo, name] of patients) {
    check(sql.value(`SELECT (SELECT COUNT(*) FROM demographic WHERE demographic_no=? AND last_name=?)
      + (SELECT COUNT(*) FROM demographicArchive WHERE demographic_no=? AND last_name=?)
      + (SELECT COUNT(*) FROM batch_billing WHERE demographic_no=? AND billing_provider_no=?)
      + (SELECT COUNT(*) FROM billing_on_cheader1 WHERE demographic_no=? AND provider_no=?)`, [demo, name, demo, name, demo, providerNo, demo, providerNo]) === '0', 'Batch fixture rows remain');
  }
  if (ownsProvider) {
    check(sql.value(`SELECT (SELECT COUNT(*) FROM provider WHERE provider_no=?)
      + (SELECT COUNT(*) FROM providersite WHERE provider_no=?)`, [providerNo, providerNo]) === '0', 'Batch provider remains');
  }
}
function batchFixture(s, tag, suffixes = ['a', 'b']) {
  const {
    sql,
    marker,
    provider
  } = s;
  const fixture = {
    providerNo: unusedProviderNo(sql),
    demos: [],
    marker,
    tag,
    suffixes
  };
  s.cleanup(() => cleanupBatch(sql, fixture));
  const p = fixture.providerNo;
  sql.transaction([{
    query: `INSERT INTO provider (provider_no,last_name,first_name,provider_type,specialty,sex,ohip_no,rma_no,status,
      lastUpdateUser,lastUpdateDate) VALUES (?,?,?,'doctor','','F',?,'','1',?,NOW())`,
    parameters: [p, marker, `Batch ${tag}`, String(randomInt(100000, 1000000)), provider]
  }, {
    query: 'INSERT INTO providersite (provider_no,site_id) SELECT ?,site_id FROM providersite WHERE provider_no=?',
    parameters: [p, provider]
  }]);
  for (const suffix of suffixes) {
    fixture.demos.push(h.insertId(sql, `INSERT INTO demographic (last_name,first_name,year_of_birth,month_of_birth,
        date_of_birth,sex,patient_status,provider_no,hc_type,province,roster_status,lastUpdateDate)
      VALUES (?,'Batch','1975','03','04','M','AC',?,'ON','ON','NR',NOW())`, `${tag} patient`, [`${marker}-${tag}${suffix}`, provider]));
  }
  for (const demo of fixture.demos) {
    sql.execute(`INSERT INTO batch_billing (demographic_no,billing_provider_no,service_code,dxcode,create_date,creator)
      VALUES (?,?,?,?,NOW(),?)`, [demo, p, CODE, DX, provider]);
  }
  check(sql.value('SELECT COUNT(*) FROM batch_billing WHERE billing_provider_no=?', [p]) === String(suffixes.length), 'Batch rows were not created');
  return fixture;
}
const batchBox = (frame, demo) => frame.locator(`input[name="bill"][value*=";${demo};"]`);
const batchBadge = (frame, demo) => frame.locator('tr', {
  has: batchBox(frame, demo)
}).locator('.batch-billing-refused');
async function openBatchList(admin, providerNo) {
  const batch = await openAdminFrame(admin, '/billing/CA/ON/BatchBill?service_code=all', 'select[name="providers"]');
  await frameNavigation(admin, batch, () => batch.locator('select[name="providers"]').selectOption(providerNo));
  return batch;
}
async function batchHeaders(s) {
  const batch = batchFixture(s, '7154-A3');
  const [female, blank] = batch.demos;
  s.sql.execute("UPDATE demographic SET sex='F' WHERE demographic_no=? AND last_name=?", [female, `${s.marker}-7154-A3a`]);
  s.sql.execute("UPDATE demographic SET hc_type='' WHERE demographic_no=? AND last_name=?", [blank, `${s.marker}-7154-A3b`]);
  const admin = await openAdministration(s);
  const page = await openBatchList(admin, batch.providerNo);
  for (const demo of batch.demos) await batchBox(page, demo).check();
  await frameNavigation(admin, page, () => page.locator('input[type="button"].btn-primary').click());
  const stored = s.sql.rows(`SELECT h.demographic_no,h.dob,h.sex,h.province,h.pay_program,h.total,
    (SELECT SUM(CAST(i.fee AS DECIMAL(14,2))) FROM billing_on_item i WHERE i.ch1_id=h.id)
    FROM billing_on_cheader1 h WHERE h.provider_no=? AND h.demographic_no IN (?,?)`, [batch.providerNo, ...batch.demos]);
  check(stored.length === 2 && stored.every(([id, dob, sex, province, program, total, sum]) => dob === '19750304' && sex === (id === female ? '2' : '1') && province === 'ON' && program === 'HCP' && money(total) === money(sum)), 'Batch did not write correct DOB, sex, province, program and line/header totals on both claims');
}
async function removedBatchRow(s) {
  const batch = batchFixture(s, '7154-A10', ['a', 'b', 'c']);
  const admin = await openAdministration(s);
  const first = await openBatchList(admin, batch.providerNo);
  const ordered = await first.locator('input[name="bill"]').evaluateAll(el => el.map(e => e.value.split(';')[2]));
  check(ordered.length === 3 && ordered.every(n => batch.demos.includes(n)), 'Batch did not display exactly the three owned rows');
  for (const id of ordered) await batchBox(first, id).check();
  const second = await s.context.newPage();
  h.wireStrictPage(second, '7154-second-batch-tab', s.recorder);
  await second.goto(first.url());
  await batchBox(second, ordered[1]).check();
  await h.withExpectedDialogs(second, () => second.locator('input[type="button"][value*="Remove"]').click());
  check(s.sql.value('SELECT COUNT(*) FROM batch_billing WHERE demographic_no=? AND billing_provider_no=?', [ordered[1], batch.providerNo]) === '0', 'The second tab did not remove the middle batch row');
  await frameNavigation(admin, first, () => first.locator('input[type="button"].btn-primary').click());
  const reason = await first.locator('#batchBillingRefusal').innerText();
  const counts = s.sql.value('SELECT COUNT(*) FROM billing_on_cheader1 WHERE provider_no=?', [batch.providerNo]);
  const gone = batchBox(first, ordered[1]);
  const middleCount = await gone.count();
  const middleText = middleCount === 1 ? await gone.locator('xpath=ancestor::tr[1]').innerText() : '';
  const namedMiddle = middleCount === 1 && await gone.isDisabled() && !(await gone.isChecked()) && /submitted row 2\b/i.test(middleText) && /no longer in the batch/i.test(middleText);
  const retained = await first.locator('input[name="bill"]:checked').evaluateAll(els => els.map(e => e.value.split(';')[2]));
  check(/no longer in the batch/i.test(reason) && namedMiddle && retained.length === 2 && retained.includes(ordered[0]) && retained.includes(ordered[2]) && counts === '0', `Removed row: named banner ${/no longer in the batch/i.test(reason)}, middle control count ${await gone.count()}, named and unchecked ${namedMiddle}, other selections retained ${retained.includes(ordered[0]) && retained.includes(ordered[2])}, claims ${Number(counts)}`);
  const screenshotDir = process.env.SCREENSHOT_DIR;
  if (screenshotDir) {
    const row = gone.locator('xpath=ancestor::tr[1]');
    // The removed row deliberately has no patient or provider data. Confirm that before capture.
    const label = (await row.innerText()).replace(/\s+/g, ' ').trim();
    check(/^Submitted row 2 No longer in the batch$/i.test(label), 'Refusal row has unexpected text; screenshot omitted');
    fs.mkdirSync(screenshotDir, {recursive: true, mode: 0o700});
    await row.screenshot({path: path.join(screenshotDir, '7154-a10-stale-row-refusal.png'), animations: 'disabled'});
  }
}
function inrFixture(s, label, providerNo = s.provider) {
  const name = `${s.marker}-${label}`;
  const baseline = new Set(s.sql.rows('SELECT id FROM billing_on_cheader1 WHERE demographic_no=?', [s.patient]).flat());
  registerInrCleanup(s, () => {
    const own = s.sql.rows('SELECT id FROM billing_on_cheader1 WHERE demographic_no=? AND demographic_name=? AND provider_no=?', [s.patient, name, providerNo]).flat().filter(id => !baseline.has(id));
    const deletes = [];
    for (const id of own) {
      deletes.push({
        query: 'DELETE FROM billing_on_item WHERE ch1_id=?',
        parameters: [id]
      }, {
        query: 'DELETE FROM billing_on_cheader1 WHERE id=? AND demographic_no=? AND demographic_name=?',
        parameters: [id, s.patient, name]
      });
    }
    deletes.push({
      query: `DELETE FROM billinginr WHERE demographic_no=? AND BINARY demographic_name=BINARY ? AND provider_no=?
        AND ${INR_SOURCE_WITHOUT_RECEIPTS}`,
      parameters: [s.patient, name, providerNo]
    });
    s.sql.transaction(deletes);
    check(s.sql.value('SELECT COUNT(*) FROM billinginr WHERE demographic_no=? AND demographic_name=?', [s.patient, name]) === '0', 'Owned INR row remained');
  });
  const id = h.insertId(s.sql, `INSERT INTO billinginr (demographic_no,demographic_name,hin,dob,provider_no,provider_ohip_no,provider_rma_no,
    creator,diagnostic_code,service_code,service_desc,billing_amount,billing_unit,createdatetime,status)
    SELECT ?,?,'1234567890','19800102',provider_no,ohip_no,COALESCE(rma_no,''),?,'286','G271A','INR management','13.05','1',NOW(),'N'
    FROM provider WHERE provider_no=?`, 'INR fixture', [s.patient, name, s.provider, providerNo]);
  return {
    id,
    name,
    providerNo
  };
}
function seedInrRetryLocations(s) {
  const { sql, marker } = s;
  return [1, 2].map(index => {
    const name = `${marker} INR location ${index}`;
    let code;
    for (let attempt = 0; attempt < 20; attempt++) {
      const candidate = String(randomInt(1000, 10000));
      if (sql.value('SELECT COUNT(*) FROM clinic_location WHERE clinic_location_no=?', [candidate]) === '0') {
        code = candidate;
        break;
      }
    }
    check(code, 'No unused four-digit clinic location code is available for the INR retry');
    const id = h.insertId(sql, 'INSERT INTO clinic_location (clinic_location_no,clinic_no,clinic_location_name) VALUES (?,1,?)',
      'INR retry clinic location', [code, name]);
    const owned = 'id=? AND clinic_no=1 AND BINARY clinic_location_no=BINARY ? AND BINARY clinic_location_name=BINARY ?';
    const parameters = [id, code, name];
    registerInrCleanup(s, () => {
      check(sql.value(`SELECT COUNT(*) FROM clinic_location WHERE ${owned}`, parameters) === '1',
        'The INR retry clinic location changed ownership');
      sql.execute(`DELETE FROM clinic_location WHERE ${owned}`, parameters);
      check(sql.value('SELECT COUNT(*) FROM clinic_location WHERE id=?', [id]) === '0',
        'The owned INR retry clinic location remained');
    });
    return code;
  });
}

function inrStoredState(s, fixture) {
  const prefix = `billinginr/${fixture.id}/`;
  return {
    source: s.sql.rows(`SELECT status,DATE_FORMAT(createdatetime,'%Y-%m-%d') FROM billinginr
      WHERE billinginr_no=? AND demographic_no=? AND BINARY demographic_name=BINARY ? AND provider_no=?`,
    [fixture.id, s.patient, fixture.name, fixture.providerNo]),
    receipts: s.sql.rows(`SELECT id,uuid,resourceName,(fileContents IS NULL AND uploadDate IS NULL AND reference_date IS NULL AND active=0)
      FROM ResourceStorage WHERE BINARY resourceType=BINARY ? AND resourceName LIKE ? ORDER BY id`, [RECEIPT_TYPE, prefix + '%']),
    claims: s.sql.rows(`SELECT h.id,h.billing_date,h.facilty_num,i.id,i.service_date,h.creator FROM billing_on_cheader1 h
      LEFT JOIN billing_on_item i ON i.ch1_id=h.id
      WHERE h.demographic_no=? AND BINARY h.demographic_name=BINARY ? AND h.provider_no=? ORDER BY h.id,i.id`,
    [s.patient, fixture.name, fixture.providerNo])
  };
}

async function inrPage(s, fixture, existingAdmin) {
  const admin = existingAdmin || (await openAdministration(s));
  const frame = await openAdminFrame(admin, INR_REPORT, 'select[name="provider"]');
  const box = field(frame, `inrbilling${fixture.id}`);
  await box.waitFor();
  return {
    admin,
    frame,
    box
  };
}
async function generateInr(s, fixture, admin, expectRedirect = false) {
  const {
    frame,
    box
  } = await inrPage(s, fixture, admin);
  await box.check();
  await field(frame, 'xml_appointment_date').fill(DAY);
  const navigated = expectRedirect ? admin.waitForEvent('framenavigated', {predicate: target => target === frame && new URL(target.url()).pathname.endsWith('/ViewInrReportINR')}) : Promise.resolve();
  return submitInr(s, frame, navigated);
}

async function submitInr(s, scope, navigated = Promise.resolve()) {
  const route = await scope.locator('form[name="serviceform"]').getAttribute('action');
  const marks = refusalMarks(s);
  const [response] = await Promise.all([awaitResponse(s.context, new URL(route, s.config.baseUrl).pathname), navigated,
    scope.locator('input[type="submit"][name="submit"]').click()]);
  if (response.status() === 409 && /already billed on this service date/i.test(await response.text())) accountForRefusal(s, response, marks);
  return response;
}

async function proveInrRetryContext(s, fixture, admin, clinicLocations, originalState, destination, saved) {
  const { frame } = await inrPage(s, fixture, admin);
  const selectProvider = frame.locator('select[name="provider"]');
  const option = await selectProvider.locator('option').evaluateAll((options, provider) => options.find(item => {
    const url = new URL(item.value, window.location.href);
    return url.pathname.endsWith('/ViewInrReportINR') && url.searchParams.get('provider_no') === provider;
  })?.value, fixture.providerNo);
  check(option, 'The owned INR provider is absent from the provider selector');
  // The selector navigates the administration parent, so the report leaves its iframe.
  await Promise.all([
    admin.waitForURL(url => url.pathname.endsWith('/ViewInrReportINR') && url.searchParams.get('provider_no') === fixture.providerNo),
    selectProvider.selectOption(option)
  ]);

  const box = field(admin, `inrbilling${fixture.id}`);
  const dateInput = field(admin, 'xml_appointment_date');
  const locationInput = admin.locator('select[name="xml_location"]');
  const providerInput = admin.locator('select[name="provider"]');
  const tokenInput = field(admin, 'carlosFormSubmission');
  const providerField = field(admin, 'provider_no');
  const defaultLocation = await locationInput.inputValue();
  const location = clinicLocations.find(code => code !== defaultLocation);
  const ownedOptions = await locationInput.locator('option').evaluateAll(options => options.map(item => item.value));
  check(location && ownedOptions.filter(code => code === location).length === 1 && await dateInput.inputValue() !== DAY,
    'The INR retry fixture did not offer a unique nondefault location and service date');
  await locationInput.selectOption(location);
  await dateInput.fill(DAY);
  await box.check();
  const originalToken = await tokenInput.inputValue();
  const refusal = await submitInr(s, admin);
  const sent = new URLSearchParams(refusal.request().postData());
  check(refusal.status() === 409 && /already billed on this service date/i.test(await admin.locator('#inr-billing-refused').innerText()),
    'The INR report did not explain its same-day refusal');
  const retryToken = await tokenInput.inputValue();
  const postedContext = sent.get('provider_no') === fixture.providerNo && sent.get('xml_appointment_date') === DAY &&
    sent.get('xml_location') === location && sent.get('carlosFormSubmission') === originalToken && sent.has(`inrbilling${fixture.id}`);
  const retainedContext = await providerField.inputValue() === fixture.providerNo &&
    new URL(await providerInput.inputValue(), admin.url()).searchParams.get('provider_no') === fixture.providerNo &&
    await dateInput.inputValue() === DAY && await locationInput.inputValue() === location;
  check(postedContext && retainedContext && originalToken && retryToken && retryToken !== originalToken && !(await box.isChecked()),
    'The INR form did not post and retain its provider, date and location with a fresh token and unticked row');
  check(JSON.stringify(inrStoredState(s, fixture)) === JSON.stringify(originalState),
    'The INR refusal changed the stored claim, claim line or exact original receipt');

  await dateInput.fill(INR_CORRECTED_DAY);
  await box.check();
  const corrected = await submitInr(s, admin);
  const retry = new URLSearchParams(corrected.request().postData());
  check(destination(corrected) === saved && retry.get('provider_no') === fixture.providerNo &&
    retry.get('xml_appointment_date') === INR_CORRECTED_DAY && retry.get('xml_location') === location &&
    retry.get('carlosFormSubmission') === retryToken && retry.has(`inrbilling${fixture.id}`),
    'Correcting the service date did not submit successfully from the refusal form');
  await admin.waitForURL(url => url.pathname.endsWith('/ViewInrReportINR') && url.searchParams.get('provider_no') === 'all');
  const stored = inrStoredState(s, fixture);
  const newClaim = stored.claims.find(row => row[1] === INR_CORRECTED_DAY);
  const newReceiptName = `billinginr/${fixture.id}/${INR_CORRECTED_DAY}`;
  const newReceipt = stored.receipts.find(row => row[2] === newReceiptName);
  check(stored.source.length === 1 && stored.source[0][0] === 'A' && stored.source[0][1] === INR_CORRECTED_DAY &&
    stored.claims.length === 2 && newClaim?.[2] === location && validId(newClaim[3]) && newClaim[4] === INR_CORRECTED_DAY && newClaim[5] === s.provider &&
    stored.receipts.length === 2 && validId(newReceipt?.[0]) && newReceipt[1] && newReceipt[3] === '1' &&
    JSON.stringify(stored.claims.filter(row => row[1] === DAY)) === JSON.stringify(originalState.claims) &&
    JSON.stringify(stored.receipts.filter(row => row[2] !== newReceiptName)) === JSON.stringify(originalState.receipts),
    'The corrected INR retry must add one dated claim and receipt while preserving the original identities');
}

function hasInrProviderReferences(sql, providerNo) {
  return sql.value(`SELECT (SELECT COUNT(*) FROM billinginr WHERE provider_no=?)
    + (SELECT COUNT(*) FROM billing_on_cheader1 WHERE provider_no=?)
    + (SELECT COUNT(*) FROM billing WHERE provider_no=?)`, [providerNo, providerNo, providerNo]) !== '0';
}

async function inrRepeats(s) {
  // The authenticated operator may bill without belonging to the OHIP provider roster.
  let providerNo;
  const providerSession = {
    ...s,
    cleanup(callback) {
      registerInrCleanup(s, () => {
        check(!providerNo || !hasInrProviderReferences(s.sql, providerNo),
          'INR fixtures still reference the owned provider; retain the provider and its history');
        return callback();
      });
    }
  };
  return withOwnedBillingRosterProvider(providerSession, async physician => {
    providerNo = physician.providerNo;
    check(providerNo !== s.provider && !hasInrProviderReferences(s.sql, providerNo),
      'The INR provider fixture must be separate from the operator and have no existing billing rows');
    await checkInrRepeats(s, providerNo);
  });
}

async function checkInrRepeats(s, providerNo) {
  const clinicLocations = seedInrRetryLocations(s);
  const fixture = inrFixture(s, 'A8', providerNo);
  trackInrBillingReceipts(s, fixture.id, fixture.name, fixture.providerNo, DAY, INR_CORRECTED_DAY);
  await withInrRetryAdministration(s, admin => verifyInrGenerationAndRetry(s, fixture, admin, clinicLocations));
}

async function withInrRetryAdministration(s, run) {
  // The provider selector navigates the administration parent. Use a separate
  // authenticated schedule tab so subsequent claims checks keep their opener.
  const schedule = await s.context.newPage();
  let admin;
  try {
    await schedule.goto(s.scheduleUrl, { waitUntil: 'domcontentloaded' });
    admin = await openAdministration({ ...s, schedule });
    return await run(admin);
  } finally {
    try {
      if (admin && admin !== schedule && !admin.isClosed()) await admin.close();
    } finally {
      if (!schedule.isClosed()) await schedule.close();
    }
  }
}

async function verifyInrGenerationAndRetry(s, fixture, admin, clinicLocations) {
  const first = await generateInr(s, fixture, admin, true);
  const iframe = admin.locator('#dynamic-content iframe').first();
  const result = await (await iframe.elementHandle()).contentFrame();
  await result.waitForURL(url => url.pathname.endsWith('/ViewInrReportINR'));
  const readRow = async scope => {
    const cell = field(scope, `inrbilling${fixture.id}`);
    if (await cell.count() !== 1) return [];
    return cell.locator('xpath=ancestor::tr[1]').locator('td').allTextContents().then(parts => parts.map(part => part.trim()));
  };
  const firstRow = await readRow(result);
  const firstResultVisible = firstRow[1] === fixture.name && firstRow[6] === DAY;
  const originalState = inrStoredState(s, fixture);
  const original = new URLSearchParams(first.request().postData());
  const replay = async form => s.context.request.post(first.url(), {
    data: form.toString(),
    headers: {
      'Content-Type': 'application/x-www-form-urlencoded'
    },
    maxRedirects: 0
  });
  const duplicate = await replay(original);
  // Follow the replay's actual Location and compare the same visible fixture row with the first result.
  const replayLocation = duplicate.headers().location;
  let sameRow = false;
  if (replayLocation && new URL(replayLocation, first.url()).origin === new URL(first.url()).origin) {
    const replayPage = await s.context.newPage();
    await replayPage.goto(new URL(replayLocation, first.url()).href);
    const replayRow = await readRow(replayPage);
    sameRow = firstResultVisible && JSON.stringify(replayRow) === JSON.stringify(firstRow);
    await replayPage.close();
  }
  const without = new URLSearchParams(original);
  without.delete('carlosFormSubmission');
  const stale = await replay(without);
  const newer = await generateInr(s, fixture, admin);
  const count = s.sql.value(`SELECT COUNT(*) FROM billing_on_cheader1
    WHERE demographic_no=? AND BINARY demographic_name=BINARY ? AND provider_no=? AND billing_date=?`,
  [s.patient, fixture.name, fixture.providerNo, DAY]);
  const destination = response => {
    const location = response.headers().location;
    if (![302, 303].includes(response.status()) || !location) return null;
    const url = new URL(location, first.url());
    return url.origin === new URL(first.url()).origin && url.pathname.endsWith('/ViewInrReportINR') && url.searchParams.get('provider_no') === 'all' ? url.pathname + url.search : null;
  };
  const saved = destination(first);
  const repeats = saved && destination(duplicate) === saved && firstResultVisible && sameRow;
  const standardStale = stale.status() === 409 && /id="formSubmissionRefused"/.test(await stale.text());
  const freshRefused = newer.status() === 409 && /already billed on this service date/i.test(await newer.text());
  check(original.has('carlosFormSubmission') && repeats && standardStale && freshRefused && count === '1', 'INR outcomes: token ' + (original.has('carlosFormSubmission') ? 'present' : 'absent') + ', original/replay HTTP ' + first.status() + '/' + duplicate.status() + ', tokenless HTTP ' + stale.status() + ', fresh HTTP ' + newer.status() + ', stored claims ' + Number(count) + ', route/visible/replay row ' + [Boolean(saved), firstResultVisible, sameRow].join('/') + ', stale/fresh banner ' + [standardStale, freshRefused].join('/'));
  const [originalReceipt] = originalState.receipts;
  check(originalState.source.length === 1 && originalState.source[0][0] === 'A' && originalState.source[0][1] === DAY &&
    originalState.claims.length === 1 && originalState.claims[0][1] === DAY && validId(originalState.claims[0][3]) &&
    originalState.claims[0][5] === s.provider &&
    originalState.receipts.length === 1 && validId(originalReceipt[0]) && originalReceipt[1] &&
    originalReceipt[2] === `billinginr/${fixture.id}/${DAY}` && originalReceipt[3] === '1',
    'The first INR result did not have its one owned claim line and exact metadata-only receipt');
  await proveInrRetryContext(s, fixture, admin, clinicLocations, originalState, destination, saved);
}
async function inrUpdate(s) {
  const fixture = inrFixture(s, 'A11');
  const originalVersion = s.sql.value('SELECT ver FROM demographic WHERE demographic_no=? AND last_name=?', [s.patient, s.marker]);
  check(originalVersion === 'ZZ', 'Expected the current synthetic chart to have its owned version code');
  // Leave space in VARCHAR(12) for the historical trailing byte after the ten-digit HIN.
  s.sql.execute("UPDATE demographic SET ver='' WHERE demographic_no=? AND last_name=? AND ver=?", [s.patient, s.marker, originalVersion]);
  // The update screen takes its HIN and DOB from the chart. An older INR record
  // may have neither, so a successful untouched form must actually update both fields.
  s.sql.execute("UPDATE billinginr SET hin='',dob='' WHERE billinginr_no=? AND demographic_no=? AND demographic_name=?", [fixture.id, s.patient, fixture.name]);
  const {
    frame,
    box
  } = await inrPage(s, fixture);
  const [page] = await Promise.all([s.context.waitForEvent('page'), frame.locator('tr').filter({
    has: box
  }).locator('a').click()]);
  h.wireStrictPage(page, '7154-inr-edit', s.recorder);
  const raw = await page.locator('form[name="serviceform"]').evaluate(form => ['demo_hin', 'demo_dob'].map(n => form.elements[n].value));
  const expected = raw.map(value => value.trim());
  // The acknowledged success page closes its window immediately, so observe the actual close
  // instead of trying to read the response body after Chromium has disposed of the document.
  const closed = page.waitForEvent('close', {timeout: 5000}).then(() => true, () => false);
  const [answer] = await Promise.all([awaitResponse(s.context, '/billing/CA/ON/inr/DbUpdateINRbilling'), page.locator('input[name="inraction"][value="update"]').click({noWaitAfter: true})]);
  const success = await closed;
  const actual = s.sql.rows('SELECT HEX(hin),HEX(dob) FROM billinginr WHERE billinginr_no=? AND demographic_no=?', [fixture.id, s.patient]);
  const posted = new URLSearchParams(answer.request().postData());
  s.sql.execute("UPDATE demographic SET ver=? WHERE demographic_no=? AND last_name=? AND ver=''", [originalVersion, s.patient, s.marker]);
  const exactDom = raw.every((value, i) => value === expected[i]);
  const exactRequest = ['demo_hin', 'demo_dob'].every((name, i) => posted.get(name) === expected[i]);
  const exactStored = expected.map((value, i) => Boolean(value) && actual.length === 1 && actual[0][i].toLowerCase() === Buffer.from(value).toString('hex'));
  const exactStorage = exactStored.every(Boolean);
  check(answer.status() === 200 && success && exactDom && exactRequest && exactStorage, `Unchanged INR update: acknowledged ${success}, exact fields ${exactDom}, exact POST ${exactRequest}, exact stored HIN/DOB ${exactStored.join('/')}`);
}
// Evaluated on the rendered hospital table so the amounts come from the matched code's row.
function premiumConfirmationRows(cells, code) {
  return cells.filter(cell => /^([A-Z]\d{3}[A-Z])\s*\(\d+\)$/.exec(cell.textContent.trim())?.[1] === code)
    .map(cell => cell.parentElement.innerText);
}

async function hospitalPremium(s) {
  const [premium] = ownCodes(s, [{
    value: '0.00',
    percentage: '0.10'
  }]);
  const before = new Set(s.sql.rows('SELECT id FROM billing_on_cheader1 WHERE demographic_no=?', [s.patient]).flat());
  s.cleanup(() => {
    for (const [id] of s.sql.rows(`SELECT DISTINCT h.id FROM billing_on_cheader1 h JOIN billing_on_item i ON i.ch1_id=h.id
      WHERE h.demographic_no=? AND i.service_code=?`, [s.patient, premium])) {
      check(!before.has(id), 'Hospital fixture matched a previous claim');
      s.sql.transaction([{
        query: 'DELETE FROM billing_on_ext WHERE billing_no=?',
        parameters: [id]
      }, {
        query: 'DELETE FROM billing_on_transaction WHERE ch1_id=?',
        parameters: [id]
      }, {
        query: 'DELETE FROM billing_on_item WHERE ch1_id=?',
        parameters: [id]
      }, {
        query: 'DELETE FROM billing_on_cheader1 WHERE id=? AND demographic_no=?',
        parameters: [id, s.patient]
      }]);
    }
  });
  const page = await s.popup(s.master, s.master.locator('#hospitalBillingLink'), '7154-hospital');
  await pickServiceDate(page);
  await fillBill(page, {
    admission: new Date(Date.now() - 86400000).toISOString().slice(0, 10),
    provider: s.provider
  });
  await field(page, 'serviceDate1').fill(premium);
  await field(page, 'serviceUnit1').fill('3');
  const nextPage = page.waitForEvent('framenavigated', {predicate: frame => frame === page.mainFrame()});
  await Promise.all([nextPage, page.locator('form[name="titlesearch"] [type=submit][name="submit"]').click()]);
  await page.waitForLoadState('domcontentloaded');
  const warned = (await text(page)).includes('is billed once; its unit count was ignored');
  const feeRows = await page.locator('td').evaluateAll(premiumConfirmationRows, premium);
  check(feeRows.length === 1, `Hospital confirmation: premium code shown ${(await text(page)).includes(premium)}, calculation shown ${(await text(page)).includes('Calculation')}, unit warning ${warned}`);
  const amounts = feeRows[0].match(/\b\d+\.\d{2}\b/g) || [];
  check(amounts.length > 0, 'Confirmation did not show a percentage line fee');
  const shown = amounts.at(-1);
  const [answer, dialogs] = await Promise.all([awaitResponse(s.context, '/billing/CA/ON/BillingShortcutPg2Save'), h.withExpectedDialogs(page, () => page.locator('input[type="submit"][name="button"][value="Save"]').click({
    noWaitAfter: true
  }))]);
  await answer.finished();
  check(answer.status() === 200 && dialogs.some(d => d.type === 'confirm'), 'Hospital save was not confirmed');
  const rows = s.sql.rows(`SELECT i.ser_num,i.fee FROM billing_on_item i JOIN billing_on_cheader1 h ON h.id=i.ch1_id
    WHERE h.demographic_no=? AND i.service_code=?`, [s.patient, premium]);
  check(warned && rows.length === 1 && rows[0][0] === '1' && money(rows[0][1]) === shown, 'Hospital billing did not warn, bill one unit, and store the displayed premium');
}
async function entryValidation(s) {
  const checks = [];
  let page = await billEditor(s);
  await field(page, 'referralCode').fill('12');
  const referral = await next(page);
  checks.push(referral.some(d => d.text === 'Wrong referral code!'));
  await page.close();
  page = await billEditor(s);
  // The admission-date input is also readonly and is normally populated by its calendar.
  await field(page, 'xml_vdate').evaluate((input, date) => { input.value = date; }, syntheticDate());
  // The calendar writes this readonly field. Exercise the year guard beyond the date picker's range.
  await field(page, 'service_date').evaluate(input => { input.value = '2999-02-03'; });
  const date = await next(page);
  checks.push(date.some(d => /wrong year/i.test(d.text)));
  await page.close();
  page = await billEditor(s);
  const sli = field(page, 'xml_slicode');
  const option = await sli.locator('option').evaluateAll(es => es.find(e => e.value.trim() === 'HOP')?.value);
  check(option, 'Bill entry offers no HOP SLI option');
  await sli.selectOption(option);
  await next(page);
  await page.getByRole('button', {
    name: /Back to Edit/i
  }).click();
  checks.push((await field(page, 'xml_slicode').inputValue()).trim() === 'HOP');
  await page.close();
  const propertiesFile = process.env.ON_BILLING_PROPERTIES || '/etc/carlos-emr/carlos.properties';
  const properties = fs.readFileSync(propertiesFile, 'utf8').split(/\r?\n/);
  const setting = properties.filter(line => /^\s*onBillingSingleClick\s*[=:]/.test(line)).pop();
  check(setting && /^\s*onBillingSingleClick\s*[=:]\s*yes\s*$/.test(setting), 'Single-click package profile is not enabled; fixture precondition failed');
  const fresh = await openOntarioBillForm(s, NAME);
  const box = fresh.page.locator('tr:visible').filter({has: fresh.page.locator('[data-service-code]')}).locator('input[type="checkbox"][name^="xml_"]:visible').first();
  check(await box.count() === 1, 'The visible service grid offered no service checkbox');
  const code = (await box.getAttribute('name')).replace(/^xml_/, '');
  await box.click();
  const posted = await fresh.page.locator('input[name^="serviceCode"]').evaluateAll(es => es.map(e => e.value));
  checks.push(Boolean(code) && posted.filter(v => v === code).length === 1);
  check(checks.every(Boolean), `Bill entry: referral alert ${checks[0]}, invalid year alert ${checks[1]}, HOP retained ${checks[2]}, single click added once ${checks[3]}`);
}
function accounts(bytes) {
  return bytes.toString('ascii').split(/[\r\n]+/).filter(r => r.startsWith('HEH')).map(r => Number(r.slice(23, 31)));
}
function byteEvidence(before, after, expectedAccounts) {
  const sorted = entries => [...entries].sort((a, b) => a - b).join(',');
  const expected = sorted(expectedAccounts);
  const valid = expectedAccounts.length === 2 && new Set(expectedAccounts).size === 2 && sorted(accounts(before)) === expected && sorted(accounts(after)) === expected && [before, after].every(b => b.toString('ascii').split(/[\r\n]+/).filter(r => r.startsWith('HEB')).length === 2);
  return {
    valid,
    equal: valid && before.equals(after),
    extraLineFeeds: valid && !before.equals(after) && Buffer.from(before.toString('ascii').replace(/(\r\n|\r|\n)(?=HEB|(?![\s\S]))/g, '$1\n'), 'ascii').equals(after)
  };
}
function ownedDiskBytes(bytes, members, marker, html) {
  if (html) {
    const contents = bytes.toString('utf8');
    return /<html>/i.test(contents) && (/OHIP No\./.test(contents) && members.some(m => contents.includes('OHIP No.' + m.ohipNo)) || contents.includes(marker));
  }
  const records = bytes.toString('ascii').split(/[\r\n]+/).filter(Boolean);
  const owned = new Set(members.flatMap(m => m.headerIds.map(Number)));
  const headers = records.filter(record => record.startsWith('HEB'));
  const bills = accounts(bytes);
  return records.every(record => /^HE[BHRTES]/.test(record)) && headers.length > 0 && headers.every(r => r.length === 79 && members.some(m => r.slice(25, 29) === m.groupNo && r.slice(29, 35) === m.ohipNo)) && bills.length > 0 && bills.every(id => owned.has(id)) && records.some(r => r.startsWith('HET'));
}
function diskFiles(s, members) {
  const {
    drainWrites,
    hasUncertainWrites
  } = require('./lib/uncertain-server-writes');
  const {
    readRegular
  } = require('./lib/owned-file-retirement');
  const dir = checkedDiskDirectory(process.env.OHIP_DISK_DIR || '/var/lib/carlos-emr/CarlosDocument/carlos/billing/download');
  const group = members[0].groupNo;
  const names = () => new Set(members.flatMap(member => diskOutputs(dir, member)));
  const disks = () => s.sql.rows('SELECT id,ohipfilename FROM billing_on_diskname WHERE groupno=? ORDER BY id', [group]);
  // Both sequences (A20) and both member previews (A2) are reserved before any generation.
  const reserved = [...new Set([...'ABCDEFGHIJKL'].flatMap(month => ['001', '002'].flatMap(sequence => [`H${month}${group}.${sequence}`, ...members.map(m => `H${month}${group}_${m.ohipNo}_${sequence}.html`)])))];
  const marks = reserved.map(() => '?').join(',');
  const refs = s.sql;
  const possibleReservations = () => {
    const cols = [['billing_on_diskname', 'ohipfilename'], ['billing_on_filename', 'htmlfilename'], ['billactivity', 'ohipfilename'], ['billactivity', 'htmlfilename'], ['billing_filename_import', 'original_filename'], ['billing_filename_import', 'imported_filename']];
    const selects = cols.map(([table, col]) => `(SELECT COUNT(*) FROM ${table} WHERE ${col} IN (${marks}))`);
    return refs.value('SELECT ' + selects.join('+'), cols.flatMap(() => reserved));
  };
  const children = member => ({
    files: refs.rows('SELECT id,disk_id FROM billing_on_filename WHERE providerno=? AND providerohipno=?', [member.providerNo, member.ohipNo]),
    headers: refs.rows('SELECT id,disk_id FROM billing_on_header WHERE group_num=? AND provider_reg_num=?', [group, member.ohipNo]),
    activities: refs.rows(`SELECT id FROM billactivity WHERE groupno=? AND providerohipno=? AND
      (ohipfilename IN (${marks}) OR htmlfilename IN (${marks}))`, [group, member.ohipNo, ...reserved, ...reserved])
  });
  const assertClear = () => {
    check(!disks().length && !names().size && possibleReservations() === '0' && members.every(m => Object.values(children(m)).every(rows => !rows.length)), 'Synthetic group has a prior or remaining disk, child, filename reservation, activity or file');
  };
  assertClear();
  s.cleanup(async () => {
    await drainWrites(s.context);
    check(!hasUncertainWrites(s.context), 'Claim-file write outcome unknown; retain fixture for reconciliation');
    const known = disks();
    const diskIds = new Set(known.map(([id]) => id));
    const statements = [];
    function remove(query, ...parameters) {
      statements.push({
        query,
        parameters
      });
    }
    function unreserve(table, id) {
      remove(`DELETE FROM billing_filename_import WHERE source_table=? AND source_id=?
        AND (original_filename IN (${marks}) OR imported_filename IN (${marks}))`, table, id, ...reserved, ...reserved);
    }
    for (const [id, filename] of known) {
      check(reserved.includes(filename), 'Unexpected owned group disk name');
      const files = refs.rows('SELECT providerno,providerohipno FROM billing_on_filename WHERE disk_id=?', [id]);
      const headers = refs.rows('SELECT group_num,provider_reg_num FROM billing_on_header WHERE disk_id=?', [id]);
      check(files.every(([p, o]) => members.some(m => m.providerNo === p && m.ohipNo === o)) && headers.every(([g, o]) => g === group && members.some(m => m.ohipNo === o)), 'Unexpected member attached to owned disk');
    }
    for (const m of members) {
      const owned = children(m);
      for (const [id, disk] of [...owned.files, ...owned.headers]) {
        check(diskIds.has(disk) || refs.value('SELECT COUNT(*) FROM billing_on_diskname WHERE id=?', [disk]) === '0', 'Possible fixture child belongs to an unrelated disk');
      }
      for (const [id] of owned.activities) {
        unreserve('billactivity', id);
        remove('DELETE FROM billactivity WHERE id=? AND groupno=? AND providerohipno=?', id, group, m.ohipNo);
      }
      for (const [id] of owned.files) {
        unreserve('billing_on_filename', id);
        remove('DELETE FROM billing_on_filename WHERE id=? AND providerno=? AND providerohipno=?', id, m.providerNo, m.ohipNo);
      }
      for (const [id] of owned.headers) {
        remove("DELETE FROM billing_on_repo WHERE category='billing_on_header' AND h_id=?", id);
        remove('DELETE FROM billing_on_header WHERE id=? AND group_num=? AND provider_reg_num=?', id, group, m.ohipNo);
      }
    }
    for (const [id] of known) {
      unreserve('billing_on_diskname', id);
      remove('DELETE FROM billing_on_diskname WHERE id=? AND groupno=?', id, group);
    }
    const observed = [];
    for (const filename of names()) {
      const base = reserved.find(n => filename === n || filename.startsWith(n + '.') || filename.includes('-' + n + '-'));
      check(base && path.basename(filename) === filename, 'Unrecognized group artifact retained');
      const file = path.join(dir, filename),
        actual = readRegular(file);
      check(actual && ownedDiskBytes(actual.bytes, members, s.marker, base.endsWith('.html')), 'Unrecognized group contents retained');
      observed.push({
        file,
        bytes: actual.bytes
      });
    }
    for (const {
      file,
      bytes
    } of observed) retireOwnedFile(file, current => current.equals(bytes));
    if (statements.length) refs.transaction(statements);
    assertClear();
  });
  return {
    disks,
    bytes(name) {
      check(reserved.includes(name) && names().has(name), 'Claim filename outside fixture');
      const observed = readRegular(path.join(dir, name));
      check(observed, 'Claim output not available');
      return observed.bytes;
    }
  };
}
function observeRegeneration(s, page, dispatch) {
  const {
    trackWrite,
    retainFixtures
  } = require('./lib/uncertain-server-writes');
  const pending = new Set();
  const track = req => {
    if (req.method() === 'POST' && new URL(req.url()).pathname.endsWith('/ViewOnregenreport')) pending.add(req);
  };
  const done = req => pending.delete(req);
  page.on('request', track);
  page.on('requestfinished', done);
  const operation = (async () => {
    let timer;
    try {
      const result = await dispatch();
      const req = result[0].request();
      pending.add(req);
      const err = await Promise.race([result[0].finished(), new Promise(resolve => {
        timer = setTimeout(() => resolve(true), 120000);
      })]);
      if (err) throw new Error('Unconfirmed disk regeneration');
      pending.delete(req);
      return result;
    } finally {
      clearTimeout(timer);
      page.off('request', track);
      page.off('requestfinished', done);
      if (pending.size) {
        retainFixtures(s.context);
        throw new Error('Regeneration outcome unknown; retain fixtures');
      }
    }
  })();
  trackWrite(s.context, operation);
  return operation;
}
async function regen(s, page, filename) {
  const row = page.locator('tr').filter({
    has: page.locator(`a[href*="filename=${encodeURIComponent(filename)}"]`)
  }).first();
  const [response, dialogs] = await observeRegeneration(s, page, () => Promise.all([page.waitForResponse(r => r.request().method() === 'POST' && new URL(r.url()).pathname.endsWith('/ViewOnregenreport'), {
    timeout: 120000
  }), h.withExpectedDialogs(page, () => row.locator('input[value="R"]').click())]));
  check(response.status() === 200 && dialogs.some(d => d.type === 'confirm'), 'Regeneration did not finish with its confirmation');
  await page.waitForLoadState('domcontentloaded');
}
const claimWindow = {
  start: DAY,
  end: DAY
};
const addClaim = (owner, tag) => owner.addClaim({
  tag,
  status: 'O',
  date: DAY,
  items: [{
    code: CODE,
    fee: '10.00'
  }]
});
const generated = (s, context, provider) => generateProviderDisk(context, s.config, s.recorder, claimWindow, provider, false, true);
async function twoMemberSession(s, members) {
  const {
    throwawayLoginFixture
  } = require('./lib/throwaway-login-fixture');
  const marker = 'FAKE-PW' + require('node:crypto').randomBytes(8).toString('hex');
  const role = 'PW' + marker.slice(-16);
  check(s.sql.value(`SELECT (SELECT COUNT(*) FROM secRole WHERE role_name=?)
    + (SELECT COUNT(*) FROM secObjPrivilege WHERE roleUserGroup=?) + (SELECT COUNT(*) FROM provider WHERE team=?)`, [role, role, role]) === '0', 'Synthetic billing team already exists');
  s.cleanup(() => {
    check(s.sql.value('SELECT COUNT(*) FROM secUserRole WHERE role_name=?', [role]) === '0', 'Synthetic role still assigned');
    s.sql.transaction([{
      query: "DELETE p FROM secObjPrivilege p JOIN secRole r ON r.role_name=p.roleUserGroup WHERE r.role_name=? AND r.description=? AND p.objectName='_team_access_privacy'",
      parameters: [role, marker]
    }, {
      query: 'DELETE FROM secRole WHERE role_name=? AND description=?',
      parameters: [role, marker]
    }]);
  });
  s.sql.transaction([{
    query: 'INSERT INTO secRole (role_name,description) VALUES (?,?)',
    parameters: [role, marker]
  }, {
    query: "INSERT INTO secObjPrivilege (roleUserGroup,objectName,privilege,priority,provider_no) VALUES (?,'_team_access_privacy','x',0,?)",
    parameters: [role, s.provider]
  }]);
  const login = throwawayLoginFixture({
    sql: s.sql,
    marker,
    provider: s.provider,
    testUser: s.config.testUser
  });
  s.cleanup(() => login.cleanup());
  login.create({
    roleNames: ['doctor', role]
  });
  for (const member of members) s.sql.execute('UPDATE provider SET team=? WHERE provider_no=? AND last_name=?', [role, member.providerNo, s.marker]);
  s.sql.execute('UPDATE provider SET team=? WHERE provider_no=? AND last_name=?', [role, login.providerNo, marker]);
  const context = await h.newContext(s.context.browser(), s.config);
  s.cleanup(async () => {
    if (context.browser()) await context.close();
  });
  await h.login(context, {
    ...s.config,
    testUser: login.username
  }, s.recorder);
  const page = await context.newPage();
  await h.gotoApp(page, s.config.baseUrl, '/billing/CA/ON/ViewBillingONMRI');
  const options = await field(page, 'providers').locator('option').evaluateAll(es => es.map(e => e.value));
  await page.close();
  const expected = ['all', ...members.map(m => m.providerNo)].sort();
  check(JSON.stringify(options.sort()) === JSON.stringify(expected), 'All Providers picker was not limited to the two owned billers');
  return context;
}
async function groupBytes(s) {
  const first = createBillingFixture(s),
    second = createBillingFixture(s);
  const members = [first, second];
  s.sql.execute('UPDATE provider SET comments=REPLACE(comments,?,?) WHERE provider_no=? AND last_name=?', [second.groupNo, first.groupNo, second.providerNo, s.marker]);
  second.groupNo = first.groupNo;
  const disk = diskFiles(s, members);
  const claims = members.map((member, i) => Number(addClaim(member, `A2-${i}`).id));
  const context = await twoMemberSession(s, members);
  const page = await generated(s, context, 'all');
  const disks = disk.disks();
  check(disks.length === 1, 'Expected exactly one two-member group disk');
  const [id, filename] = disks[0];
  check(s.sql.value('SELECT COUNT(DISTINCT providerno) FROM billing_on_filename WHERE disk_id=?', [id]) === '2', 'Both group members were not registered');
  const before = disk.bytes(filename);
  await regen(s, page, filename);
  const evidence = byteEvidence(before, disk.bytes(filename), claims);
  check(evidence.valid, 'Generated or regenerated group disk did not contain both claim accounts and two batch headers');
  const after = disk.bytes(filename);
  const lineFeeds = bytes => bytes.reduce((sum, b) => sum + Number(b === 10), 0);
  check(evidence.equal, `Group regeneration changed the generated bytes: additional LF bytes ${lineFeeds(after) - lineFeeds(before)}, generated/regenerated final byte ${before.at(-1)}/${after.at(-1)}, only extra member separators ${evidence.extraLineFeeds}`);
}
// The published warning combines the provider prefix, claim reasons, and guidance in one list item.
function claimWarning(warningItems, id) {
  const claimBlocks = warningItems.flatMap(item => item
    .split(/\s+The file was written\./, 1)[0]
    .split(/(?=\bThe billing no:\s*\d+\s)/i));
  const matching = claimBlocks.map(block => block.trim()).filter(block =>
    /^The billing no:\s*(\d+)\s/i.exec(block)?.[1] === String(id));
  return matching.length === 1 ? matching[0] : '';
}

async function filedLater(s) {
  const member = createBillingFixture(s);
  const disk = diskFiles(s, [member]);
  const control = addClaim(member, 'A20-control');
  const twice = addClaim(member, 'A20-refiled');
  await generated(s, s.context, member.providerNo);
  const [[, fileOne]] = disk.disks();
  const firstIds = accounts(disk.bytes(fileOne));
  check(firstIds.includes(Number(control.id)) && firstIds.includes(Number(twice.id)), 'First disk lacked both fixture claims');
  // Prepare the refiled state without changing the first filing's stored batch link.
  s.sql.execute("UPDATE billing_on_cheader1 SET status='O' WHERE id=? AND provider_no=? AND demographic_no=? AND header_id IS NOT NULL", [twice.id, member.providerNo, s.patient]);
  const page = await generated(s, s.context, member.providerNo);
  const disks = disk.disks();
  check(disks.length === 2 && accounts(disk.bytes(disks[1][1])).includes(Number(twice.id)), 'Reopened claim was not filed in the second disk');
  const linkage = () => s.sql.value('SELECT header_id FROM billing_on_cheader1 WHERE id=? AND provider_no=?', [twice.id, member.providerNo]);
  const secondBatch = linkage();
  check(s.sql.value('SELECT disk_id FROM billing_on_header WHERE id=?', [secondBatch]) === disks[1][0], 'Refiled claim did not link to second disk');
  await regen(s, page, fileOne);
  const warnings = await page.locator('#ohip-generation-warnings li').allInnerTexts();
  const warning = claimWarning(warnings, twice.id);
  check(/was sent again in a later claim file and was left out of this regenerated file/i.test(warning) && linkage() === secondBatch && accounts(disk.bytes(fileOne)).join(',') === String(control.id), 'Old regeneration did not name and exclude the refiled claim while preserving its second-batch link');
}
async function leftOutClaims(s) {
  const member = createBillingFixture(s);
  const disk = diskFiles(s, [member]);
  const accepted = addClaim(member, 'A5-valid');
  const omits = [];
  for (const [program, province] of [['WCB', 'BC'], ['HCP', 'US-AK']]) {
    const marker = `${s.marker}-A5-${program}`;
    let id;
    s.cleanup(() => {
      check(s.sql.value('SELECT COUNT(*) FROM billing_on_cheader1 WHERE demographic_no=? AND provider_no<>?', [id, member.providerNo]) === '0', 'Synthetic claim chart has other invoices');
      s.sql.execute('DELETE FROM demographic WHERE demographic_no=? AND last_name=?', [id, marker]);
    });
    id = h.insertId(s.sql, `INSERT INTO demographic (last_name,first_name,year_of_birth,month_of_birth,date_of_birth,sex,
      patient_status,provider_no,hc_type,hin,ver,province,roster_status,lastUpdateDate)
      SELECT ?,'Browser','1980','01','02','F','AC',provider_no,?,hin,ver,province,'NR',NOW()
      FROM demographic WHERE demographic_no=? AND last_name=?`, 'Synthetic provincial chart', [marker, province, s.patient, s.marker]);
    const c = addClaim(member, program);
    s.sql.execute('UPDATE billing_on_cheader1 SET demographic_no=?,province=?,pay_program=? WHERE id=? AND provider_no=?', [id, province, program, c.id, member.providerNo]);
    omits.push(c.id);
  }
  const page = await generated(s, s.context, member.providerNo);
  const rows = disk.disks(),
    body = await page.locator('body').innerText();
  check(!/Header 2 length wrong/i.test(body), 'Header 2 length wrong refused the provider file although one eligible claim remained');
  check(rows.length === 1 && accounts(disk.bytes(rows[0][1])).join(',') === String(accepted.id), 'Provider file did not contain exactly the valid claim');
  const warnings = await page.locator('#ohip-generation-warnings li').allInnerTexts();
  for (const [index, id] of omits.entries()) {
    const line = claimWarning(warnings, id);
    const reason = index === 0 ? /WCB claim for a patient whose health card is not from Ontario/i : /not a two-letter province code/i;
    check(line && reason.test(line) && /left out/i.test(line) && s.sql.value('SELECT status FROM billing_on_cheader1 WHERE id=? AND provider_no=?', [id, member.providerNo]) === 'O', 'An ineligible claim was not named with its own refusal reason and original status');
  }
}
async function creator(s) {
  // An ordinary submission can omit the browser's redundant creator field. Both versions get
  // the same authorized request. Legacy null/empty creator is a conclusive attribution regression.
  const {
    authenticatedProbe
  } = require('./lib/authenticated-probe');
  const name = `${s.marker}-F7`;
  const [code] = ownCodes(s, [{
    value: '7.00',
    percentage: ''
  }]);
  const {
    sql,
    provider,
    patient
  } = s;
  const biller = createBillingFixture(s);
  const billingProvider = biller.providerNo;
  const ohip = biller.ohipNo;
  check(/^\d{6}$/.test(ohip), 'A session billing provider with a valid OHIP number is required');
  const fields = {
    demo_name: name,
    demo_hin: '',
    demo_dob: '19800102'
  };
  s.cleanup(() => {
    const actions = [];
    for (const [id] of sql.rows('SELECT billing_no FROM billing WHERE demographic_no=? AND demographic_name=? AND provider_no=?', [patient, name, billingProvider])) {
      actions.push({
        query: 'DELETE FROM billingdetail WHERE billing_no=? AND service_code=?',
        parameters: [id, code]
      }, {
        query: 'DELETE FROM billing WHERE billing_no=? AND demographic_no=? AND demographic_name=?',
        parameters: [id, patient, name]
      });
    }
    actions.push({
      query: 'DELETE FROM billinginr WHERE demographic_no=? AND demographic_name=? AND service_code=?',
      parameters: [patient, name, code]
    }, {
      query: 'DELETE FROM batch_billing WHERE demographic_no=? AND billing_provider_no=? AND service_code=?',
      parameters: [patient, billingProvider, code]
    });
    sql.transaction(actions);
    check(sql.value(`SELECT (SELECT COUNT(*) FROM billing WHERE demographic_no=? AND demographic_name=?)
      +(SELECT COUNT(*) FROM billinginr WHERE demographic_no=? AND demographic_name=?)
      +(SELECT COUNT(*) FROM batch_billing WHERE demographic_no=? AND service_code=?)`, [patient, name, patient, name, patient, code]) === '0', 'Creator fixture rows remained');
  });
  const post = async (route, form) => {
    const r = await authenticatedProbe(s, s.config.baseUrl + route, {
      method: 'POST',
      allowPost: true,
      mutatingPost: true,
      form,
      maxRedirects: 0
    });
    check([200, 302, 303].includes(r.status()), 'Creator verification could not submit a valid authenticated form');
    await r.dispose();
  };
  await post('/billing/CA/ON/specialtyBilling/fluBilling/DbAddFluBilling', {
    ...fields,
    functionid: patient,
    providers: `${ohip}##${billingProvider}`,
    clinicNo: '1',
    appointment_no: '0',
    svcCode: code,
    dxCode: DX,
    docdate: DAY,
    apptDate: DAY,
    start_time: '09:00',
    xml_billtype: 'O',
    xml_visittype: '00'
  });
  await post('/billing/CA/ON/inr/DbINRbilling', {
    ...fields,
    demoid: patient,
    provider_no: billingProvider,
    provider_ohip_no: ohip,
    provider_rma_no: '',
    diag_code: DX,
    service_code: code,
    service_desc: 'Synthetic INR',
    service_amount: '7.00',
    service_unit: '1'
  });
  await post('/billing/CA/ON/BatchBill?method=add', {
    demographic_no: patient,
    providers: billingProvider,
    xml_other1: code,
    xml_diagnostic_detail: DX,
    createdate: '2003/02/05 09:00:00'
  });
  const values = [sql.rows('SELECT creator FROM billing WHERE demographic_no=? AND demographic_name=? AND provider_no=?', [patient, name, billingProvider]), sql.rows('SELECT creator FROM billinginr WHERE demographic_no=? AND demographic_name=? AND service_code=?', [patient, name, code]), sql.rows('SELECT creator FROM batch_billing WHERE demographic_no=? AND billing_provider_no=? AND service_code=?', [patient, billingProvider, code])];
  check(values.every(r => r.length === 1), 'Flu/INR/Batch creator outcomes: ' + values.map(rows => !rows.length ? 'no row' : rows.length > 1 ? 'multiple rows' : rows[0][0] === provider ? 'authenticated' : 'unattributed').join('/'));
  const missing = ['Flu', 'INR', 'Batch'].filter((_, i) => values[i][0][0] !== provider);
  check(!missing.length, 'Authenticated creator was not recorded by: ' + missing.join(', '));
}
const cases = [['A1', settlement], ['A2', groupBytes], ['A3', batchHeaders], ['A4', hospitalPremium], ['A5', leftOutClaims], ['A6', duplicateLines], ['A7', units], ['A8', inrRepeats], ['A9', s => premiums(s, false)], ['A15', s => premiums(s, true)], ['A10', removedBatchRow], ['A11', inrUpdate], ['A14', entryValidation], ['A16', lateRow], ['A18', staleCorrection], ['A20', filedLater], ['A21', icons], ['F7', creator]];
async function workflow(s) {
  const steps = stepRunner(s, {
    name: NAME,
    stepCount: cases.length
  });
  for (const [id, run] of cases) await steps.run(`7154-${id}`, () => run(s));
  steps.finish();
}
if (require.main === module) runWorkflow(NAME, workflow);
module.exports = {
  workflow,
  byteEvidence,
  accounts,
  accountForRefusal,
  ownedDiskBytes
};
