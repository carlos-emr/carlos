#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * You may redistribute it and/or modify it under version 3 of the License,
 * or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * Installed Ontario checks for issue #7154, using owned synthetic data.
 * @since 2026-12-10
 */
'use strict';

const fs = require('node:fs');
const path = require('node:path');
const { createHash } = require('node:crypto');
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { runWorkflow } = require('./lib/workflow-session');
const { authenticatedProbe } = require('./lib/authenticated-probe');
const { readRegular, retireOwnedFile } = require('./lib/owned-file-retirement');
const { retainFixtures } = require('./lib/uncertain-server-writes');
const { check, CheckFailure, stepRunner } = require('./lib/billing-on-step-runner');
const { createOwnedBillingPhysician } = require('./lib/owned-billing-physician');
const { selectBillingReportContext } = require('./lib/billing-report-context');
const { captureNativeInvoiceContext, openHistory, historyRow, openCorrection, awaitResponse, fillDate }
  = require('./billing-on-invoice-third-party-playwright-checks');
const { revealAuditLink } = require('./lib/playwright-link-audit');
const { requirePoppler } = require('./lib/stored-pdf-documents');
const { saveDownload, scratchDir } = require('./lib/export-content-helpers');
const { pageCount, pageText } = require('./lib/pdf-graph');

const NAME = 'billing-on-7154-payments';
const STEPS = 11;
const PAYMENT = '/billing/CA/ON/billingON3rdPayments';
const STATUS = '/billing/CA/ON/ViewBillingONStatus';
const RECEIVED = '/billing/CA/ON/BillingONPayment';
const PAYMENT_TYPES = '/billing/CA/ON/managePaymentType';
const LIST_PRINT = '/BillingInvoiceListPrint';
const INVOICE_PREVIEW = '/billing/CA/ON/ViewBillingON3rdInv';

async function stage(label, operation) {
  try {
    return await operation();
  } catch (error) {
    if (error instanceof CheckFailure || typeof error?.exitCode === 'number') throw error;
    let reason = 'browser or fixture operation failed';
    if (error?.name === 'TimeoutError') reason = 'timed out';
    else if (/no resource with given identifier|failed to read response body/i.test(error?.message || '')) {
      reason = 'the browser discarded the response body';
    } else if (/strict mode violation/i.test(error?.message || '')) reason = 'selector matched more than one control';
    else if (/not a valid.*option|did not find some options/i.test(error?.message || '')) reason = 'expected form option was absent';
    else if (/expected .* to be checked|did not change its state/i.test(error?.message || '')) reason = 'checkbox failed to change state';
    else if (/element.*detached|page.*closed/i.test(error?.message || '')) reason = 'page or control was detached';
    check(false, label + ' — ' + reason);
  }
}

function invoiceDestination(bill) {
  return INVOICE_PREVIEW + '?billingNo=' + encodeURIComponent(bill.id);
}
const assertId = id => check(/^[1-9]\d*$/.test(id), 'Fixture did not return a positive ID');
const money = cents => (cents / 100).toFixed(2);
const normalized = text => text.replace(/[\s\u00a0]+/g, ' ').trim();
const dollars = value => normalized(value).replace(/^(?:[A-Z]{2,3}\s*)?\p{Sc}?\s*/u, '');
const observedMoney = value => /^-?\d+\.\d{2}$/.test(value || '') ? value : 'unavailable';
const resultCount = value => /^\d+$/.test(value || '') ? value : 'unavailable';
const statement = (query, parameters) => ({ query, parameters });

/** A bill is recoverable by its reserved comment even if the insert reply is lost. */
function ownedBills(s, physician, billingContext) {
  const { sql, patient, marker, provider } = s;
  const owner = marker + '-T47-';
  const expected = new Map();
  const ids = new Set();
  const diskClaims = new Set();
  const sentinelCopies = new Map();
  const [day, previousDay, nextDay] = sql.rows('SELECT CURDATE() - INTERVAL 2 DAY, CURDATE() - INTERVAL 3 DAY, CURDATE() - INTERVAL 1 DAY')[0];
  const privateCodes = sql.rows(`SELECT DISTINCT service_code FROM billingservice WHERE LEFT(service_code,1)='_'
    AND billingservice_date<=? AND COALESCE(termination_date,'9999-12-31')>=? ORDER BY service_code LIMIT 2`, [day, day]).flat();
  check(privateCodes.length === 2 && privateCodes.every(code => /^_[A-Z0-9_]{1,9}$/.test(code)),
    'Two valid private codes are required for the printable Ontario fixtures');
  const payType = sql.value('SELECT id FROM billing_payment_type ORDER BY id LIMIT 1');
  assertId(payType);

  function children(id) {
    return sql.rows('SELECT id, service_code FROM billing_on_item WHERE ch1_id=? ORDER BY id', [id]);
  }
  function cleanDisks(id) {
    const known = invoiceCopies(new Set([id]));
    for (const [filename, metadata] of known) {
      check(metadata.kind === 'file', 'Unexpected non-file in owned invoice output');
      retireOwnedFile(filename, bytes => createHash('sha256').update(bytes).digest('hex') === metadata.sha256
        && (sentinelCopies.get(filename)?.equals(bytes) || hasInvoiceHeading(bytes, 1, id)));
    }
    check(invoiceCopies(new Set([id])).size === 0, 'Invoice fixture PDF was retained');
  }
  const dependent = physician.dependentSession;
  dependent.cleanup(() => {
    const owned = sql.rows(`SELECT id, comment1, demographic_no, provider_no FROM billing_on_cheader1
      WHERE demographic_no=? AND provider_no=? AND LEFT(comment1,?)=?`,
    [patient, billingContext.providerNo, owner.length, owner]);
    for (const id of ids) {
      check(owned.some(row => row[0] === id), 'A recorded invoice no longer has its fixture identity');
    }
    const removals = [];
    const checks = [];
    for (const [id, comment, demo, billingProvider] of owned) {
      assertId(id);
      check(demo === patient && billingProvider === billingContext.providerNo, 'Invoice lost its patient or physician owner');
      const recorded = [...expected.values()].filter(entry => comment === entry.comment || comment.startsWith(entry.comment + '\n'));
      check(recorded.length === 1, 'Invoice marker has ambiguous ownership');
      const bill = recorded[0];
      if (bill.id) check(bill.id === id, 'Two invoices claim the same fixture marker');
      const itemRows = children(id);
      check(itemRows.length <= bill.codes.length && itemRows.every(([itemId, code], index) => {
        assertId(itemId);
        return code === bill.codes[index] && (!bill.items[index] || bill.items[index] === itemId);
      }), 'An invoice line changed ownership');
      if (diskClaims.has(id)) cleanDisks(id);
      const remove = (table, where, args) => {
        removals.push(statement(`DELETE FROM ${table} WHERE ${where}`, args));
        checks.push([table, where, args]);
      };
      for (const [itemId] of itemRows) remove('billing_on_repo', "category='billing_on_item' AND h_id=?", [itemId]);
      remove('billing_on_repo', "category='billing_on_cheader1' AND h_id=?", [id]);
      remove('billing_on_proc', 'object=?', [id]);
      remove('log', "content='billing' AND contentId=? AND demographic_no=?", [id, patient]);
      remove('log', "action='delete' AND contentId=? AND provider_no=? AND demographic_no=?", [id, provider, patient]);
      remove('billing_on_eareport', 'billing_no=?', [id]);
      remove('radetail', 'billing_no=? AND providerohip_no=?', [id, billingContext.ohipNo]);
      remove('billing_on_transaction', 'ch1_id=?', [id]);
      remove('billing_on_item_payment', 'ch1_id=?', [id]);
      remove('billing_on_payment', 'billing_no=?', [id]);
      remove('billing_on_ext', 'billing_no=?', [id]);
      remove('billing_on_item', 'ch1_id=?', [id]);
      remove('billing_on_cheader1', 'id=? AND demographic_no=? AND provider_no=?', [id, patient, billingContext.providerNo]);
    }
    if (removals.length) sql.transaction(removals);
    for (const [table, where, args] of checks) {
      check(sql.value(`SELECT COUNT(*) FROM ${table} WHERE ${where}`, args) === '0', 'Owned billing fixture rows remain after cleanup');
    }
  });

  function bill(label, { program = 'PAT', status = 'P', date = day, amounts = [10000],
    codes = amounts.map((_, index) => privateCodes[index]), paid = 0 } = {}) {
    check(!expected.has(label) && amounts.length === codes.length && codes.every(Boolean), 'Invalid or duplicate bill fixture');
    const comment = owner + label;
    const bill = { comment, codes, items: [], date };
    expected.set(label, bill);
    bill.id = sql.insertId(`INSERT INTO billing_on_cheader1
      (header_id,transc_id,rec_id,hin,ver,dob,pay_program,payee,ref_num,facilty_num,admission_date,ref_lab_num,man_review,
      location,demographic_no,provider_no,appointment_no,demographic_name,sex,province,billing_date,billing_time,total,
      paid,status,comment1,visittype,provider_ohip_no,provider_rma_no,apptProvider_no,asstProvider_no,creator,clinic)
      VALUES (0,'HE','H','','','19800102',?,'P','','','','','','',?,?,0,?,'2','ON',?,'09:00:00',?,?,?,?,'00',?,'','','',?,?)`,
    [program, patient, billingContext.providerNo, marker + ',Workflow', date,
      money(amounts.reduce((total, amount) => total + amount, 0)), money(paid), status, comment,
      billingContext.ohipNo, provider, billingContext.multisites ? billingContext.clinic : null]);
    assertId(bill.id);
    ids.add(bill.id);
    check(invoiceCopies(new Set([bill.id])).size === 0, 'Existing invoice output collides with a new fixture ID');
    diskClaims.add(bill.id);
    for (const [index, amount] of amounts.entries()) {
      const item = sql.insertId(`INSERT INTO billing_on_item
        (ch1_id,transc_id,rec_id,service_code,fee,ser_num,service_date,dx,dx1,dx2,status)
        VALUES (?,'HE','T',?,?,'1',?,'250','','',?)`, [bill.id, codes[index], money(amount), date, status === 'D' ? 'P' : status]);
      assertId(item);
      bill.items.push(item);
    }
    return bill;
  }
  function ext(bill, key, value, paymentId = null) {
    sql.execute(`INSERT INTO billing_on_ext (billing_no,demographic_no,key_val,value,date_time,status,payment_id)
      VALUES (?,?,?,?,NOW(),'1',?)`, [bill.id, patient, key, value, paymentId]);
  }
  function payment(bill, { index = 0, paid = 0, refund = 0, discount = 0, time = day + ' 12:00:00' }) {
    const id = sql.insertId(`INSERT INTO billing_on_payment
      (billing_no,pay_date,paymentTypeId,creator,total_payment,total_discount,total_refund,total_credit)
      VALUES (?,?,?,?,?,?,?,0)`, [bill.id, time, payType, provider, money(paid), money(discount), money(refund)]);
    assertId(id);
    sql.execute(`INSERT INTO billing_on_item_payment
      (ch1_id,billing_on_payment_id,billing_on_item_id,payment_timestamp,paid,refund,discount,credit)
      VALUES (?,?,?,?,?,?,?,0)`, [bill.id, id, bill.items[index], time, money(paid), money(refund), money(discount)]);
    return id;
  }
  function snapshot(bill) {
    return JSON.stringify([
      sql.rows('SELECT * FROM billing_on_cheader1 WHERE id=?', [bill.id]),
      sql.rows('SELECT * FROM billing_on_item WHERE ch1_id=? ORDER BY id', [bill.id]),
      sql.rows('SELECT * FROM billing_on_payment WHERE billing_no=? ORDER BY payment_id', [bill.id]),
      sql.rows('SELECT * FROM billing_on_item_payment WHERE ch1_id=? ORDER BY id', [bill.id]),
      sql.rows('SELECT * FROM billing_on_transaction WHERE ch1_id=? ORDER BY id', [bill.id]),
      sql.rows('SELECT * FROM billing_on_ext WHERE billing_no=? ORDER BY id', [bill.id]),
    ]);
  }
  function deletionAudit(bill) {
    return sql.rows(`SELECT id,provider_no,demographic_no,content,data FROM log
      WHERE action='delete' AND contentId=? ORDER BY id`, [bill.id]);
  }
  function preserveSentinel() {
    const sentinel = bill('untouched-control', { date: sql.value('SELECT CURDATE() - INTERVAL 8 DAY'), paid: 2000 });
    const receipt = payment(sentinel, { paid: 2000 });
    ext(sentinel, 'payment', '20.00');
    sql.execute(`INSERT INTO log (dateTime,provider_no,action,content,contentId,demographic_no,data)
      VALUES (NOW(),?,'delete','billing',?,?,?)`, [provider, sentinel.id, patient, 'paymentId=' + receipt]);
    const filename = path.join(invoiceDirectory(), `BillingInvoice${sentinel.id}_fixture-sentinel.pdf`);
    const bytes = Buffer.from('FAKE untouched invoice fixture');
    fs.writeFileSync(filename, bytes, { flag: 'wx', mode: 0o600 });
    sentinelCopies.set(filename, bytes);
    const before = snapshot(sentinel);
    const audit = deletionAudit(sentinel);
    s.cleanup(() => {
      check(snapshot(sentinel) === before && sameRows(deletionAudit(sentinel), audit),
        'An unrelated control invoice or audit row changed');
      check(readRegular(filename)?.bytes.equals(bytes), 'An unrelated invoice fixture file changed');
    });
  }
  return { bill, ext, payment, snapshot, deletionAudit, preserveSentinel, day, previousDay, nextDay, payType };
}

const sameRows = (left, right) => JSON.stringify(left) === JSON.stringify(right);

function invoiceDirectory() {
  const invoiceDir = process.env.INVOICE_DIR || '/var/lib/carlos-emr/CarlosDocument/carlos/billing/invoices';
  const directory = fs.realpathSync(invoiceDir);
  check(fs.statSync(directory).isDirectory(), 'Installed invoice directory is unreadable');
  return directory;
}

function invoiceCopies(ids) {
  const directory = invoiceDirectory();
  const result = new Map();
  for (const entry of fs.readdirSync(directory, { withFileTypes: true })) {
    const match = /^BillingInvoice(\d+)_.*\.pdf$/.exec(entry.name);
    if (!match || !ids.has(match[1])) continue;
    const filename = path.join(directory, entry.name);
    const bytes = entry.isFile() ? readRegular(filename)?.bytes : null;
    result.set(filename, { id: match[1], kind: bytes ? 'file' : 'other',
      sha256: bytes ? createHash('sha256').update(bytes).digest('hex') : null });
  }
  return result;
}

function diskSnapshot(ids) {
  return JSON.stringify([...invoiceCopies(new Set(ids))].sort(([a], [b]) => a.localeCompare(b)));
}

async function openPaymentsWindow(s, bill) {
  const history = await openHistory(s);
  const correction = await openCorrection(s, history, bill.id);
  const link = correction.locator('#thirdPartyPymnt a', { hasText: 'Payments List' });
  check(await link.count() === 1, 'The correction page has no unique Payments List link');
  const { page } = await ui.clickOpensPopupOrNavigates(correction, link, {
    context: s.context, recorder: s.recorder, label: '7154-payments', timeout: 20000,
  });
  await verifyPaymentForm(page, bill);
  return page;
}

async function verifyPaymentForm(page, bill) {
  const form = page.locator('#editPayment');
  await form.waitFor();
  check(await form.locator('input[name="billingNo"]').inputValue() === bill.id, 'The payment form is for another invoice');
  check(await form.locator('input[name="itemId"]').inputValue() === bill.items[0], 'The payment form is for another line');
}

async function openPaymentAction(s, bill) {
  const page = await s.context.newPage();
  h.wireStrictPage(page, '7154-payment-action', s.recorder);
  await h.gotoApp(page, s.config.baseUrl, PAYMENT + '?billingNo=' + encodeURIComponent(bill.id));
  await verifyPaymentForm(page, bill);
  return page;
}

async function post(s, route, form, { timeout = 30000, redirectTo } = {}) {
  const params = new URLSearchParams();
  for (const [field, raw] of Object.entries(form)) {
    for (const value of Array.isArray(raw) ? raw : [raw]) params.append(field, value);
  }
  return authenticatedProbe(s, h.appUrl(s.config.baseUrl, route), {
    method: 'POST', allowPost: true, mutatingPost: true, timeout, redirectTo,
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    data: params.toString(),
  });
}

/** Returns the payments list that a refusal shows, and an empty text after a deletion. */
async function removePayment(s, bill, id) {
  const response = await post(s, PAYMENT + 'Delete', { billingNo: bill.id, id }, { redirectTo: PAYMENT });
  try {
    if (response.status() === 302) {
      check(new URL(response.headers().location, s.config.baseUrl).search === '?billingNo=' + bill.id,
        'Payment deletion did not lead back to the payments of its invoice');
      return '';
    }
    check(response.status() === 200 && response.headers()['content-type']?.includes('text/html'),
      'A refused payment deletion did not return its HTML payments list');
    const html = await response.text();
    check(html.includes('PAYMENTS LIST'), 'The returned page was not the payments list');
    return html;
  } finally {
    await response.dispose();
  }
}

async function balance(page) {
  const total = page.getByText('Balance:', { exact: true }).locator('xpath=ancestor::tr[1]');
  check(await total.count() === 1, 'The payments list has no unique total-balance row');
  return dollars(await total.locator('td').last().innerText());
}

async function openReport(s, route, ready, admin) {
  if (!admin || admin.isClosed()) {
    ({ page: admin } = await ui.clickOpensPopupOrNavigates(s.schedule, s.schedule.locator('#admin-panel, #admin2').first(),
      { context: s.context, recorder: s.recorder, label: '7154-administration', timeout: 20000 }));
  }
  const link = admin.locator(`a[rel$="${route}"]`).first();
  await link.waitFor({ state: 'attached' });
  await revealAuditLink(admin, link, 20000);
  await link.click();
  const iframe = admin.locator('#dynamic-content iframe').first();
  await iframe.waitFor();
  const frame = await (await iframe.elementHandle()).contentFrame();
  check(frame, 'Administration did not open the report frame');
  await frame.locator(ready).waitFor();
  return { admin, frame };
}

async function submitReport(report, select) {
  const { admin, frame } = report;
  const [navigation] = await Promise.all([
    admin.waitForEvent('framenavigated', { predicate: f => f === frame, timeout: 30000 }),
    frame.locator(select).click(),
  ]);
  await navigation.waitForLoadState('domcontentloaded');
  await h.assertNotErrorPage(frame, 'Ontario report');
}

async function statusReport(s, context, {
  day, program = 'PAT', status = 'statusTypeBillPatient', paymentStart = '', paymentEnd = '', raCode = '', includePatient = true, admin,
}) {
  const report = await openReport(s, STATUS, 'form[name="serviceform"]', admin);
  const { frame } = report;
  await selectBillingReportContext(frame, context);
  for (const box of await frame.locator('input[name="billType"]').all()) {
    await box.setChecked(await box.inputValue() === program);
  }
  if (includePatient) await frame.locator('input[name="demographicNo"]').fill(s.patient);
  await fillDate(frame, '#xml_vdate', day);
  await fillDate(frame, '#xml_appointment_date', day);
  if (paymentStart) await fillDate(frame, '#paymentStartDate', paymentStart);
  if (paymentEnd) await fillDate(frame, '#paymentEndDate', paymentEnd);
  await frame.locator('input[name="raCode"]').fill(raCode);
  await frame.locator('#' + status).check();
  await submitReport(report, 'form[name="serviceform"] input[type="submit"][value="Create Report"]');
  return report;
}

function statusRows(frame, bill) {
  return frame.locator('#bListTable tbody tr').filter({
    has: frame.locator(`a[href$="BillingONCorrection?billing_no=${bill.id}"]`),
  });
}

async function statusCount(frame) {
  const footer = frame.getByText('Count:', { exact: true }).locator('xpath=ancestor::tr[1]');
  check(await footer.count() === 1, 'The status report has no unique count footer');
  return normalized(await footer.locator('td').nth(1).innerText());
}

async function reportMoney(frame, label) {
  const footer = frame.getByText('Count:', { exact: true }).locator('xpath=ancestor::tr[1]');
  const cells = (await footer.locator('td').allInnerTexts()).map(normalized);
  const paid = cells.find(value => value.startsWith('Paid:'));
  if (label === 'Paid:') return paid && dollars(paid.slice(5));
  const index = cells.indexOf('Total:');
  return index >= 0 && dollars(cells[index + 1]);
}

async function invoicePage(s, bill) {
  const history = await openHistory(s);
  const row = historyRow(history, bill.id);
  await row.waitFor();
  const invoice = await s.popup(history, row.getByRole('link', { name: 'Print', exact: true }), '7154-invoice');
  await invoice.locator('#invoiceNo').waitFor({ state: 'attached' });
  check(await invoice.locator('#invoiceNo').inputValue() === bill.id, 'Invoice popup belongs to another claim');
  return invoice;
}

async function printPdf(page, directory, click, timeout = 60000) {
  const pdf = await saveDownload(page, directory, click, { timeout });
  check(pdf.bytes.subarray(0, 4).toString('latin1') === '%PDF', 'The print response is not a PDF');
  return pdf.bytes;
}

function hasInvoiceHeading(bytes, page, id) {
  return bytes.subarray(0, 4).toString('latin1') === '%PDF'
    && pageText(bytes, page).split('\n').some(line => normalized(line) === 'Invoice - ' + id);
}

async function paymentAndRefund(s, f) {
  const bill = f.bill('C1', { paid: 5000 });
  const original = f.payment(bill, { paid: 6000, discount: 500, time: f.previousDay + ' 10:00:00' });
  const refund = f.payment(bill, { refund: 1000, time: f.day + ' 10:00:00' });
  f.ext(bill, 'payment', '50.00');
  f.ext(bill, 'discount', '5.00');
  f.ext(bill, 'refund', '10.00');
  const page = await openPaymentsWindow(s, bill);
  const balanceBefore = await balance(page);
  const before = f.snapshot(bill);
  const auditBefore = f.deletionAudit(bill);
  const reason = await removePayment(s, bill, original);
  const discount = () => s.sql.value("SELECT value FROM billing_on_ext WHERE billing_no=? AND key_val='discount' AND status='1' ORDER BY id DESC LIMIT 1",
    [bill.id]);
  if (!reason.includes('Delete the refunds recorded after this payment first.')) {
    const stillExists = s.sql.value('SELECT COUNT(*) FROM billing_on_payment WHERE payment_id=? AND billing_no=?', [original, bill.id]);
    check(false, 'Early deletion did not show the refund-order refusal; discounted payment remained=' + (stillExists === '1')
      + ', initial displayed balance=' + observedMoney(balanceBefore) + ', discount after request=' + observedMoney(discount())
      + ', additional invoice deletion events=' + (f.deletionAudit(bill).length - auditBefore.length));
  }
  check(f.snapshot(bill) === before, 'The refused payment removal changed the invoice');
  check(sameRows(f.deletionAudit(bill), auditBefore),
    'The refused payment removal wrote a deletion audit entry');
  await removePayment(s, bill, refund);
  await removePayment(s, bill, original);
  check(s.sql.value('SELECT COUNT(*) FROM billing_on_payment WHERE billing_no=?', [bill.id]) === '0',
    'Deleting the refund and payment retained a payment row');
  check(s.sql.value('SELECT COUNT(*) FROM billing_on_item_payment WHERE ch1_id=?', [bill.id]) === '0',
    'Deleting the refund and payment retained an item allocation');
  check(discount() === '0.00', 'The deleted payment left its discount on the bill');
  check(s.sql.value('SELECT paid FROM billing_on_cheader1 WHERE id=?', [bill.id]) === '0.00',
    'The deleted payment left money paid on the bill');
  await page.reload({ waitUntil: 'domcontentloaded' });
  check(await balance(page) === '100.00', 'The invoice balance after both removals is not 100.00');
  check(balanceBefore === '45.00', 'The balance with payment, discount and refund is not 45.00');
}

async function billToPdf(s, f, directory) {
  const { sql, marker, patient } = s;
  const code = '_' + marker.slice(-7).toUpperCase();
  const description = 'Forms & letters';
  const insurer = 'FAKE Insurer & Co';
  const street = '47 Fake Fixture Avenue';
  let feeId;
  check(sql.value('SELECT COUNT(*) FROM billingservice WHERE service_code=?', [code]) === '0', 'Synthetic PDF code collided');
  s.cleanup(() => {
    const candidates = sql.rows(`SELECT billingservice_no,description FROM billingservice
      WHERE service_code=? AND region='ON'`, [code]);
    if (feeId) check(candidates.length === 1 && candidates[0][0] === feeId, 'The private catalogue fixture changed identity');
    check(candidates.length <= 1 && candidates.every(row => row[1] === description), 'The private catalogue fixture changed ownership');
    for (const [id] of candidates) {
      sql.execute('DELETE FROM billingservice WHERE billingservice_no=? AND service_code=? AND description=?', [id, code, description]);
    }
    check(sql.value("SELECT COUNT(*) FROM billingservice WHERE service_code=? AND region='ON'", [code]) === '0',
      'Owned private code remained in the catalogue');
  });
  feeId = sql.insertId(`INSERT INTO billingservice (service_compositecode,service_code,description,value,percentage,
    billingservice_date,region,termination_date) VALUES (?,?,?,'100.00','0.00',?,'ON','9999-12-31')`,
  [code, code, description, f.previousDay]);
  assertId(feeId);
  sql.execute('UPDATE demographic SET address=? WHERE demographic_no=? AND last_name=?', [street, patient, marker]);
  check(sql.value('SELECT address FROM demographic WHERE demographic_no=? AND last_name=?', [patient, marker]) === street,
    'The synthetic patient has no fixture street');
  const bill = f.bill('C2', { codes: [code] });
  f.ext(bill, 'billTo', insurer);
  f.ext(bill, 'useBillTo', 'off');
  const invoice = await invoicePage(s, bill);
  const pdf = await printPdf(invoice, directory, () => invoice.locator('input[name="printInvoice"]').click());
  const content = normalized(pageText(pdf, 1));
  check(content.includes(description), 'The printed item text lost its ampersand or description');
  check(content.includes(insurer), 'The PDF did not print the stored Bill-To');
  check(!content.includes(marker) && !content.includes(street), 'The PDF used the patient name or street instead of the stored Bill-To');
}

async function statusRowsAndTotals(s, f, context) {
  const bill = f.bill('C3-paid', { status: 'S', amounts: [5000, 5000], paid: 9000 });
  f.payment(bill, { paid: 3000, time: f.day + ' 08:00:00' });
  f.payment(bill, { paid: 3000, time: f.day + ' 09:00:00' });
  f.payment(bill, { index: 1, paid: 4000, time: f.day + ' 10:00:00' });
  f.payment(bill, { refund: 1000, time: f.nextDay + ' 10:00:00' });
  f.ext(bill, 'payment', '90.00');
  f.ext(bill, 'refund', '10.00');
  const priorOnly = f.bill('C3-outside-window', { status: 'S', amounts: [3000], paid: 3000 });
  f.payment(priorOnly, { paid: 3000, time: f.previousDay + ' 10:00:00' });
  f.ext(priorOnly, 'payment', '30.00');
  const unfiltered = await statusReport(s, context, { day: f.day, status: 'statusTypeSettled' });
  check(await statusRows(unfiltered.frame, priorOnly).count() === 1,
    'The same-day invoice paid outside the window was absent before applying the payment dates');
  const settled = await statusReport(s, context, {
    day: f.day, status: 'statusTypeSettled', paymentStart: f.day, paymentEnd: f.day, admin: unfiltered.admin,
  });
  check(await settled.frame.locator('#paymentStartDate').inputValue() === f.day
    && await settled.frame.locator('#paymentEndDate').inputValue() === f.day, 'The status response did not retain both payment dates');
  const outsideWindowCount = await statusRows(settled.frame, priorOnly).count();
  const billRows = await statusRows(settled.frame, bill).all();
  const items = await Promise.all(billRows.map(async row => {
    const [code, billed, paid] = (await row.locator('td').allInnerTexts()).slice(6, 9).map(normalized);
    return [code, dollars(billed), dollars(paid)];
  }));
  const billed = await reportMoney(settled.frame, 'Total:');
  const paid = await reportMoney(settled.frame, 'Paid:');

  // The Rejected radio opens a different EA table without the Count footer.
  // The RA code and count fix applies to ordinary claim rows in Invoice Reports.
  const included = f.bill('C3-RA-in', { program: 'HCP', status: 'B', codes: ['A007A'] });
  const excluded = f.bill('C3-RA-out', { program: 'HCP', status: 'B', codes: ['A007A'] });
  const reportName = s.marker.slice(-14) + 'C3.001';
  const raIds = () => s.sql.rows('SELECT raheader_no FROM raheader WHERE filename=?', [reportName]).flat();
  check(raIds().length === 0, 'Synthetic RA header name collided');
  let ra;
  s.cleanup(() => {
    const candidates = raIds();
    check(candidates.length <= 1 && (!ra || candidates[0] === ra), 'RA header changed ownership');
    for (const id of candidates) {
      check(s.sql.value('SELECT COUNT(*) FROM radetail WHERE raheader_no=? AND (providerohip_no<>? OR billing_no<>?)',
        [id, context.ohipNo, included.id]) === '0', 'RA header has unrelated details');
      s.sql.transaction([
        statement('DELETE FROM radetail WHERE raheader_no=? AND providerohip_no=? AND billing_no=?',
          [id, context.ohipNo, included.id]),
        statement('DELETE FROM raheader WHERE raheader_no=? AND filename=?', [id, reportName]),
      ]);
      check(s.sql.value('SELECT COUNT(*) FROM radetail WHERE raheader_no=?', [id]) === '0', 'RA fixture details were retained');
    }
    check(raIds().length === 0, 'Owned RA header was retained');
  });
  ra = s.sql.insertId("INSERT INTO raheader (filename,paymentdate,status,readdate) VALUES (?,?,'N',?)",
    [reportName, f.day.replace(/-/g, ''), f.day]);
  assertId(ra);
  s.sql.execute(`INSERT INTO radetail (raheader_no,providerohip_no,billing_no,service_code,service_count,hin,
    amountclaim,amountpay,service_date,error_code,billtype,claim_no) VALUES (?,?,?,'A007A','01','','10000','0',?,'33','HCP','FAKE-C3')`,
  [ra, context.ohipNo, included.id, f.day.replace(/-/g, '')]);
  const options = { day: f.day, program: 'HCP', status: 'statusTypeSubmittedOHIP', admin: settled.admin };
  const withoutCode = (await statusReport(s, context, options)).frame;
  check(await statusRows(withoutCode, included).count() === 1 && await statusRows(withoutCode, excluded).count() === 1,
    'The RA filter control did not show both claims');
  const filtered = (await statusReport(s, context, { ...options, raCode: '33' })).frame;
  check(await statusRows(filtered, included).count() === 1 && await statusRows(filtered, excluded).count() === 0,
    'RA code 33 did not return exactly the matching invoice');
  const patientCount = await statusCount(filtered);
  const errorId = s.sql.insertId(`INSERT INTO billing_on_eareport (providerohip_no,group_no,specialty,process_date,hin,
     ver,dob,billing_no,ref_no,facility,admitted_date,claim_error,code,fee,unit,code_date,dx,exp,code_error,report_name,status,comment)
     VALUES (?,'0000','00',?,'','',NULL,?,'','',NULL,'EH1','A007A','100.00','1',?,'250','','EH1',?,'N',?)`,
  [context.ohipNo, f.day, included.id, f.day, 'FAKE-7154-EA', s.marker]);
  assertId(errorId);
  const rejected = (await statusReport(s, context, { ...options, status: 'statusTypeRejected', includePatient: false })).frame;
  const error = rejected.locator('#rejectTbl #BillingErrorRow_' + errorId);
  check(await error.count() === 1 && await error.getByText(included.id, { exact: true }).count() === 1,
    'The separate Rejected EA report lost its owned error row');
  const failures = [];
  if (outsideWindowCount) failures.push('a bill paid wholly outside the window had ' + outsideWindowCount + ' row(s)');
  if (items.length !== 2) failures.push('payment-date result returned ' + items.length + ' rows, expected two');
  const expected = [['50.00', '50.00'], ['50.00', '40.00']];
  for (const [index, code] of bill.codes.entries()) {
    const amounts = items.filter(item => item[0] === code).map(item => item.slice(1));
    if (!sameRows(amounts, [expected[index]])) {
      failures.push('item ' + (index + 1) + ' billed/paid=' + amounts.map(values => values.map(observedMoney).join('/')).join(','));
    }
  }
  if (billed !== '100.00') failures.push('billed total=' + observedMoney(billed) + ', expected 100.00');
  if (paid !== '90.00') failures.push('paid total=' + observedMoney(paid) + ', expected net 90.00');
  if (patientCount !== '1') failures.push('RA-filtered Count=' + resultCount(patientCount) + ', expected one visible row');
  check(failures.length === 0, failures.join(', '));
}

async function paymentsReceived(s, f, context) {
  const bill = f.bill('C5', { paid: 7000 });
  const first = f.payment(bill, { paid: 3000, time: f.previousDay + ' 11:00:00' });
  const second = f.payment(bill, { paid: 4000, time: f.day + ' 11:00:00' });
  f.ext(bill, 'payment', '70.00');
  const report = await openReport(s, RECEIVED, 'form[name="billingPaymentForm"]');
  const { frame } = report;
  await frame.locator('select[name="providerList"]').selectOption(context.providerNo);
  await fillDate(frame, '#startDateText', f.day);
  await fillDate(frame, '#endDateText', f.day);
  await submitReport(report, 'form[name="billingPaymentForm"] input[type="submit"]');
  const thirdParty = frame.locator('table').filter({
    has: frame.locator(`td a[onclick*="billing_no=${bill.id}'"]`),
  }).last();
  const detailRow = thirdParty.locator('tr').filter({ has: frame.locator(`td a[onclick*="billing_no=${bill.id}'"]`) });
  check(await detailRow.count() === 1, 'Payments Received did not show the owned invoice exactly once');
  const paidInWindow = dollars(await detailRow.locator('td').nth(7).innerText());
  const outstandingRow = detailRow.locator('xpath=following-sibling::tr[2]/td[@colspan="11"]');
  check(await outstandingRow.count() === 1, 'Payments Received omitted the owned outstanding row');
  const outstanding = dollars(await outstandingRow.innerText());

  // Neither payment uses this synthetic type. Only the invoice payMethod references it.
  const typeName = 'FAKE ' + s.marker.slice(-16);
  let typeId;
  const findType = () => s.sql.value('SELECT id FROM billing_payment_type WHERE payment_type=?', [typeName]);
  check(!findType(), 'Synthetic payment type collided');
  s.cleanup(() => {
    const current = findType();
    if (!current) return;
    assertId(current);
    check(!typeId || current === typeId, 'Synthetic payment type ID changed');
    s.sql.execute('DELETE FROM billing_payment_type WHERE id=? AND payment_type=?', [current, typeName]);
    check(!findType(), 'The owned payment type was retained');
  });
  typeId = s.sql.insertId('INSERT INTO billing_payment_type (payment_type) VALUES (?)', [typeName]);
  assertId(typeId);
  f.ext(bill, 'payMethod', typeId);
  check(s.sql.value('SELECT COUNT(*) FROM billing_on_payment WHERE paymentTypeId=?', [typeId]) === '0',
    'An unexpected payment also uses the synthetic payment type');
  const admin = await openReport(s, PAYMENT_TYPES, '#tblBillType', report.admin);
  let response;
  const alerts = await h.withExpectedDialogs(admin.admin, async () => {
    [response] = await Promise.all([
      awaitResponse(s.context, '/billing/CA/ON/removePaymentType'),
      admin.admin.waitForEvent('dialog', { timeout: 20000 }),
      admin.frame.locator(`#tblBillType a[data-paymenttypeid="${typeId}"]`).click(),
    ]);
    await response.finished();
  });
  check(response.status() === 200, 'Payment type remove did not complete as a business response');
  const result = await response.json();
  const refused = Number(result.ret) === 1 && result.reason === 'This payment type is recorded on some bills!'
    && alerts.some(alert => alert.text.includes(result.reason)) && findType() === typeId;
  if (findType() === typeId) s.sql.execute('DELETE FROM billing_payment_type WHERE id=? AND payment_type=?', [typeId, typeName]);
  check(!findType(), 'Could not create the owned already-missing payment type state');
  const history = await stage('Open history for the unavailable payment type', () => openHistory(s));
  const preview = historyRow(history, bill.id).getByRole('link', { name: 'Print', exact: true });
  check(await preview.count() === 1, 'History did not offer the owned invoice preview');
  const [navigation, invoice] = await stage('Navigate to the invoice with the unavailable type', () => Promise.all([
    s.context.waitForEvent('response', {
      timeout: 20000,
      predicate: response => {
        const url = new URL(response.url());
        return response.request().method() === 'GET' && url.pathname.endsWith(INVOICE_PREVIEW)
          && url.searchParams.get('billingNo') === bill.id;
      },
    }),
    ui.clickOpensPopupOrNavigates(history, preview, {
      context: s.context, recorder: s.recorder, label: '7154-C5-legacy-invoice', timeout: 20000, checkErrorPage: false,
    }),
  ]));
  const previewStatus = navigation.status();
  check([200, 500].includes(previewStatus), 'The owned unavailable-type invoice preview did not reach the application');
  const hasMissingTypeLabel = previewStatus === 200
    && await invoice.page.getByText('(Payment type no longer available)', { exact: true }).count() === 1;
  check(s.sql.value('SELECT COUNT(*) FROM billing_on_payment WHERE billing_no=? AND payment_id IN (?,?)',
    [bill.id, first, second]) === '2', 'Payment type lookup or removal modified the underlying payments');

  const failures = [];
  if (paidInWindow !== '40.00') failures.push('the item row includes out-of-window payments');
  if (outstanding !== '30.00') failures.push('the outstanding balance is not 30.00');
  if (!refused) failures.push('management removed or failed to visibly refuse the referenced type');
  if (previewStatus === 500) failures.push('the owned invoice with the already removed payment type returned HTTP 500');
  else if (!hasMissingTypeLabel) failures.push('the invoice omitted the already removed type notice');
  check(failures.length === 0, failures.join(', '));
}

async function statusSelection(s, f, context) {
  const bill = f.bill('C8', { date: f.previousDay });
  const { frame } = await statusReport(s, context, { day: bill.date });
  const all = await frame.locator('#ALL').isChecked();
  const boxes = frame.locator('#bListTable input[name="invoiceAction"]');
  check(await boxes.count() === 1 && await boxes.inputValue() === bill.id && !await boxes.isChecked(),
    'The one-row Action fixture was not independently selectable');
  await frame.locator('#bListTable thead a[onclick*="checkAll"]').click();
  const selected = await boxes.isChecked();
  await frame.locator('#bListTable thead a[onclick*="checkAll"]').click();
  const deselected = !await boxes.isChecked();
  const failures = [];
  if (all) failures.push('ALL remained selected when only Bill Patient was selected');
  if (!selected || !deselected) failures.push('the Action header did not toggle the one invoice');
  check(failures.length === 0, failures.join(', '));
}

async function badDebtSettlement(s, f) {
  const bill = f.bill('F1', { status: 'X' });
  const page = await stage('Open the bad-debt invoice payment form', () => openPaymentAction(s, bill));
  const before = f.snapshot(bill);
  await stage('Fill the native bad-debt settlement form', async () => {
    await page.locator('#sel0').selectOption('payment');
    await page.locator('#payment0').fill('10.00');
    await page.locator('#payment0').dispatchEvent('change');
    await fillDate(page, '#paymentDate', f.day);
    await page.locator('#editPayment input[name="paymentType"]').first().check();
  });
  let response;
  const dialogs = await h.withExpectedDialogs(page, async () => {
    [response] = await stage('Capture the native Save & settle response and reload', () => Promise.all([
      page.waitForResponse(candidate => {
        const request = candidate.request();
        if (request.method() !== 'POST' || !new URL(candidate.url()).pathname.endsWith(PAYMENT + 'Save')) return false;
        const submitted = new URLSearchParams(request.postData() || '');
        return submitted.get('billingNo') === bill.id && submitted.get('status') === 'S';
      }, { timeout: 20000 }),
      page.waitForEvent('load', { timeout: 25000 }),
      page.locator('#saveAndSettleBtn').click(),
    ]));
  });
  check(response.status() === 200 && (response.headers()['content-type'] || '').includes('application/json'),
    'Save & settle did not return business JSON for its owned POST');
  check(dialogs.length === 1, 'Save & settle did not give one visible business outcome');
  // This dialog comes from the native AJAX success path, which consumes the JSON and
  // reloads the page. Inspecting the old response body after the reload can fail in Chromium.
  const reason = 'This bill cannot be settled from its current status; payment not saved.';
  const newStatus = s.sql.value('SELECT status FROM billing_on_cheader1 WHERE id=?', [bill.id]);
  const payments = s.sql.value('SELECT COUNT(*) FROM billing_on_payment WHERE billing_no=?', [bill.id]);
  if (newStatus === 'S' && payments === '1' && dialogs[0].text === 'Save payments successfully!') {
    check(false, 'Save & settle accepted a payment and settled a bad-debt bill');
  }
  check(dialogs[0].text === reason, 'Save & settle did not show the specific bad-debt refusal');
  check(newStatus === 'X' && f.snapshot(bill) === before, 'Refused settlement changed billing state');
}

async function statusRefusals(s, f) {
  const hcp = f.bill('F2-HCP', { program: 'HCP', status: 'O', codes: ['A007A'] });
  const deleted = f.bill('F2-D', { status: 'D' });
  const deletion = f.bill('F2-delete', { status: 'D', paid: 1000 });
  const existing = f.payment(deletion, { paid: 1000 });
  f.ext(deletion, 'payment', '10.00');
  const reason = 'Payments can only be recorded on a third-party bill that is not deleted; payment not saved.';
  const failures = [];
  for (const [label, bill] of [['Ministry', hcp], ['deleted', deleted]]) {
    const before = f.snapshot(bill);
    const page = await openPaymentAction(s, bill);
    const token = await page.locator('#editPayment input[name="carlosFormSubmission"]').inputValue();
    check(token, 'The actual payment form gave no submission token');
    const response = await post(s, PAYMENT + 'Save', {
      billingNo: bill.id, itemId: bill.items[0], sel: 'payment', payment: '10.00', discount: '0.00',
      paymentType: f.payType, paymentDate: f.day,
      carlosFormSubmission: token,
    });
    try {
      check(response.status() === 200 && response.headers()['content-type']?.includes('application/json'),
        'Save did not return the action JSON; fixture session or route may be invalid');
      const result = await response.json();
      if (Number(result.ret) !== 1 || result.reason !== reason) failures.push(`${label} payment was not refused for bill status`);
      if (f.snapshot(bill) !== before) failures.push(`${label} payment attempt changed the bill`);
    } finally {
      await response.dispose();
    }
  }
  const before = f.snapshot(deletion);
  const returned = await removePayment(s, deletion, existing);
  if (!returned.includes('Payments on a Ministry or deleted bill cannot be deleted here.')
      || !returned.includes(`onViewPayment('${existing}')`)) {
    failures.push('deleted bill removal did not visibly refuse and display the retained payment');
  }
  if (f.snapshot(deletion) !== before) failures.push('the removal changed the deleted bill');
  check(failures.length === 0, failures.join(', '));
}

/** Neither button sends a typed date that does not exist, and the server records nothing under it either. */
async function impossiblePaymentDate(s, f) {
  const bill = f.bill('impossible-date');
  const before = f.snapshot(bill);
  const page = await stage('Open the payment form for the impossible date', () => openPaymentAction(s, bill));
  const failures = [];
  let sent = 0;
  page.on('request', request => {
    if (request.method() === 'POST' && new URL(request.url()).pathname.endsWith(PAYMENT + 'Save')) sent++;
  });
  const date = page.locator('#paymentDate');
  await page.locator('#payment0').fill('10.00');
  for (const [name, button] of [['Save', '#saveBtn'], ['Save & settle', '#saveAndSettleBtn']]) {
    await stage('Type the impossible date and press ' + name, async () => {
      await date.fill('');
      await date.pressSequentially('2026-02-31');
      await page.locator(button).click();
    });
    if (sent !== 0) failures.push(name + ' sent the impossible date');
    if (await date.inputValue() !== '2026-02-31' || await date.getAttribute('aria-invalid') !== 'true') {
      failures.push('the date is not left as typed and marked after ' + name);
    }
    if (await page.locator('#payment0').inputValue() !== '10.00') failures.push(name + ' discarded the typed amount');
    sent = 0;
  }
  const response = await post(s, PAYMENT + 'Save', {
    billingNo: bill.id, itemId: bill.items[0], sel: 'payment', payment: '10.00', discount: '0.00',
    paymentType: f.payType, paymentDate: '2026-02-31',
    carlosFormSubmission: await page.locator('#editPayment input[name="carlosFormSubmission"]').inputValue(),
  });
  try {
    check(response.status() === 200 && response.headers()['content-type']?.includes('application/json'),
      'Save did not return the action JSON; fixture session or route may be invalid');
    if (Number((await response.json()).ret) !== 1) failures.push('the server accepted the impossible date');
  } finally {
    await response.dispose();
  }
  if (f.snapshot(bill) !== before) failures.push('the impossible date changed the invoice');
  check(failures.length === 0, failures.join(', '));
}

async function paymentDeletionAudit(s, f) {
  const bill = f.bill('F3', { paid: 1000 });
  const payment = f.payment(bill, { paid: 1000 });
  f.ext(bill, 'payment', '10.00');
  await stage('Open the owned invoice payment list', () => openPaymentAction(s, bill));
  const previous = s.sql.value('SELECT COALESCE(MAX(id),0) FROM log');
  const before = f.deletionAudit(bill);
  check(before.length === 0, 'Fixture already has a deletion audit entry');
  await stage('Delete the exact payment through the authenticated payments page', () => removePayment(s, bill, payment));
  check(s.sql.value('SELECT COUNT(*) FROM billing_on_payment WHERE payment_id=? AND billing_no=?',
    [payment, bill.id]) === '0', 'The normal payment deletion did not commit');
  let rows;
  const deadline = Date.now() + 5000;
  do {
    rows = f.deletionAudit(bill).filter(row => !before.some(previousRow => previousRow[0] === row[0]));
    if (rows.length) break;
    await new Promise(resolve => setTimeout(resolve, 200));
  } while (Date.now() < deadline);
  check(rows.length === 1, 'A committed payment deletion produced ' + rows.length + ' invoice deletion events, expected one');
  const [id, actor, patient, content, data] = rows[0];
  check(BigInt(id) > BigInt(previous) && actor === s.provider && patient === s.patient && content === 'billing'
    && data === 'paymentId=' + payment, 'The deletion audit did not identify the exact actor, patient and payment');
}

const listPrint = frame => frame.locator('form[name="invoiceForm"] a[onclick*="submitForm"]');
function printedComments(s, bills) {
  return s.sql.rows(`SELECT id,comment1 FROM billing_on_cheader1 WHERE id IN (${bills.map(() => '?').join(',')}) ORDER BY id`,
    bills.map(bill => bill.id));
}

async function bulkPrint(s, f, context, directory) {
  const date = s.sql.value('SELECT CURDATE() - INTERVAL 5 DAY');
  const bills = Array.from({ length: 101 }, (_, i) => f.bill('F6-' + i, { date }));
  const ids = bills.map(bill => bill.id);
  const report = await statusReport(s, context, { day: date });
  const { admin, frame } = report;
  const invoiceForm = frame.locator('form[name="invoiceForm"]');
  const nativePost = await invoiceForm.evaluate(form => form.method) === 'post';
  const boxes = invoiceForm.locator('input[name="invoiceAction"]');
  check(await boxes.count() === 101, 'The Print boundary requires precisely 101 owned invoice controls');
  for (const box of await boxes.all()) {
    check(ids.includes(await box.inputValue()), 'The boundary report contains an unrelated invoice');
    await box.check();
  }
  const beforeFiles = diskSnapshot(ids);
  const beforeComments = JSON.stringify(printedComments(s, bills));
  const notice = 'Select at most 100 invoices to print at once.';
  let permittedIds = [];
  let nativeRequests = 0;
  let completedNative = 0;
  let suppressedRequests = 0;
  // Keep the route guard until Administration closes, including after a failed or timed-out click.
  // Even a late over-limit request has different IDs and cannot reach the server.
  await admin.route(url => url.pathname.endsWith(LIST_PRINT), async intercepted => {
    const request = intercepted.request();
    const actual = new URLSearchParams(request.postData() || '').getAll('invoiceAction').sort();
    if (request.method() === 'POST' && permittedIds.length > 0 && nativeRequests === completedNative
        && sameRows(actual, permittedIds)) {
      nativeRequests++;
      await intercepted.continue();
    } else {
      suppressedRequests++;
      await intercepted.fulfill({ status: 204, body: '' });
    }
  });
  async function printNativeSelection(report, selected) {
    const { frame } = report;
    check(await frame.locator('form[name="invoiceForm"]').evaluate(form => form.method) === 'post',
      'The successful list print no longer declares POST');
    for (const bill of selected) await frame.locator('#invoiceAction' + bill.id).check();
    check(await frame.locator('input[name="invoiceAction"]:checked').count() === selected.length,
      'The positive list-print control did not select exactly the requested invoices');
    const before = nativeRequests;
    permittedIds = selected.map(bill => bill.id).sort();
    const bytes = await stage(`Save the ${selected.length}-invoice native list print PDF`,
      () => printPdf(admin, directory, () => listPrint(frame).click(), 180000));
    permittedIds = [];
    completedNative++;
    check(nativeRequests === before + 1, 'The positive control did not send one native POST for its exact owned IDs');
    return bytes;
  }
  try {
    let alerts = [];
    if (nativePost) {
      alerts = await stage('Observe the native 101-invoice client refusal',
        () => h.withExpectedDialogs(admin, () => listPrint(frame).click()));
    }
    check(diskSnapshot(ids) === beforeFiles && JSON.stringify(printedComments(s, bills)) === beforeComments,
      'The 101-item client selection wrote a PDF copy or print comment');

    // An over-limit POST is a business-boundary request using only owned invoices.
    const response = await stage('Submit the oversized 101-invoice form by POST',
      () => post(s, LIST_PRINT, { invoiceAction: ids }, { timeout: 120000 }));
    let serverRefused;
    let boundaryStatus;
    try {
      boundaryStatus = response.status();
      if (boundaryStatus === 400) {
        serverRefused = (await response.text()).includes(notice);
      } else if (boundaryStatus === 200 && response.headers()['content-type']?.includes('application/pdf')) {
        serverRefused = false;
      } else {
        check(false, 'The 101-item form did not reach the application print boundary');
      }
    } finally {
      await response.dispose();
    }
    const unchanged = diskSnapshot(ids) === beforeFiles && JSON.stringify(printedComments(s, bills)) === beforeComments;
    if (nativePost) {
      const atLimit = bills.slice(0, 100);
      // The 101-item UI refusal leaves the report in place. Deselect exactly
      // the omitted invoice so the at-limit test uses the same 101 owned controls.
      await stage('Reduce the native selection to exactly 100',
        () => frame.locator('#invoiceAction' + bills.at(-1).id).uncheck());
      const limitBytes = await stage('Select and print exactly 100 owned invoices',
        () => printNativeSelection(report, atLimit));
      check(pageCount(limitBytes) === 100, 'The accepted 100-invoice boundary did not include 100 pages');
      const copies = [...invoiceCopies(new Set(ids)).values()];
      check(copies.length === 100 && atLimit.every(bill => copies.filter(copy => copy.id === bill.id).length === 1),
        'The 100-invoice boundary did not write exactly one copy per selected invoice');
    }
    // Use a separate pair so a prior 100- or 101-item print cannot satisfy either invoice's output assertion.
    // The historical form declares GET, so the frozen positive control uses the ordinary authenticated POST action.
    const pairDate = s.sql.value('SELECT CURDATE() - INTERVAL 7 DAY');
    const selected = [f.bill('F6-positive-1', { date: pairDate }), f.bill('F6-positive-2', { date: pairDate })];
    const selectedIds = selected.map(bill => bill.id);
    const scopedIds = new Set([...ids, ...selectedIds]);
    const filesBeforeSuccess = invoiceCopies(scopedIds);
    const commentsBeforeSuccess = new Map(printedComments(s, [...bills, ...selected]));
    let bytes;
    if (nativePost) {
      const freshReport = await stage('Open the fresh report for the two-invoice control',
        () => statusReport(s, context, { day: pairDate, admin }));
      bytes = await printNativeSelection(freshReport, selected);
    } else {
      const positive = await post(s, LIST_PRINT, { invoiceAction: selectedIds }, { timeout: 120000 });
      try {
        check(positive.status() === 200 && positive.headers()['content-type']?.includes('application/pdf'),
          'The frozen two-invoice POST control did not deliver a PDF');
        bytes = await positive.body();
      } finally {
        await positive.dispose();
      }
    }
    check(pageCount(bytes) === 2, 'The two-invoice list did not create a two-page PDF');
    const pages = [1, 2].map(page => selectedIds.filter(id => hasInvoiceHeading(bytes, page, id)));
    check(pages.every(matches => matches.length === 1) && new Set(pages.flat()).size === 2,
      'The two-invoice list did not contain one exact invoice heading for each selected ID');

    const filesAfterSuccess = invoiceCopies(scopedIds);
    const newFiles = [...filesAfterSuccess].filter(([filename]) => !filesBeforeSuccess.has(filename));
    check(newFiles.length === 2 && selectedIds.every(id => {
      const copies = newFiles.filter(([, metadata]) => metadata.id === id);
      return copies.length === 1 && copies[0][1].kind === 'file'
        && hasInvoiceHeading(readRegular(copies[0][0]).bytes, 1, id);
    }), 'List print did not write exactly one new correct PDF per selected invoice');
    check([...filesBeforeSuccess].every(([filename, metadata]) => filesAfterSuccess.get(filename)?.sha256 === metadata.sha256),
      'Printing two invoices changed a pre-existing output');
    for (const [id, comment] of printedComments(s, [...bills, ...selected])) {
      const previous = commentsBeforeSuccess.get(id);
      check(selectedIds.includes(id) ? comment.startsWith(previous + '\nPrinted') : comment === previous,
        'Printing two invoices stamped the wrong invoice or left a selected one unstamped');
    }
    if (admin !== s.schedule) await admin.close();
    const failures = [];
    if (!nativePost) failures.push('the frozen native list form declared GET and was not submitted');
    if (nativePost && (suppressedRequests !== 0 || alerts.length !== 1 || alerts[0].text !== notice)) {
      failures.push('the UI attempted or did not visibly refuse the 101-item selection');
    }
    if (!serverRefused) failures.push('the 101-item POST returned ' + boundaryStatus + ' without the expected notice');
    if (!unchanged) failures.push('the over-limit POST wrote a copy or print comment');
    check(failures.length === 0, failures.join(', '));
  } finally {
    permittedIds = [];
    if (nativeRequests > completedNative) retainFixtures(s.context);
    if (admin !== s.schedule && !admin.isClosed()) await admin.close();
  }
}

async function printMethodContract(s, f, context) {
  const date = s.sql.value('SELECT CURDATE() - INTERVAL 6 DAY');
  const bill = f.bill('F8', { date });
  const { frame } = await statusReport(s, context, { day: date });
  const listForm = frame.locator('form[name="invoiceForm"]');
  const listMethod = await stage('Read the native list-print form method', () => listForm.evaluate(form => form.method));
  // Observe the historical declaration without sending its unsafe GET.
  check(listMethod === 'post', 'The native invoice list print declares GET and was not submitted');
  const invoice = await s.context.newPage();
  h.wireStrictPage(invoice, '7154-F8-single-invoice', s.recorder);
  await stage('Open the owned read-only invoice preview', () => h.gotoApp(invoice, s.config.baseUrl, invoiceDestination(bill)));
  const singleForm = invoice.locator('form[action$="/BillingInvoicePrint"]');
  const form = await stage('Read the native single-invoice print method',
    () => singleForm.evaluate(node => ({ method: node.method, id: new FormData(node).get('invoiceNo') })));
  check(form.method === 'post' && form.id === bill.id, 'The owned single-invoice print form does not declare POST');

  const before = f.snapshot(bill);
  const beforeFiles = diskSnapshot([bill.id]);
  for (const [route, parameter] of [
    ['/BillingInvoicePrint', 'invoiceNo'],
    [LIST_PRINT, 'invoiceAction'],
    ['/BillingInvoice', 'invoiceNo'],
  ]) {
    for (const method of ['GET', 'HEAD']) {
      const response = await stage(`Probe the owned ${route} ${method} refusal`,
        () => authenticatedProbe(s, h.appUrl(s.config.baseUrl, route), {
          method, params: { [parameter]: bill.id },
        }));
      try {
        check(response.status() === 405 && response.headers().allow === 'POST', `${route} did not refuse ${method} with Allow: POST`);
      } finally {
        await response.dispose();
      }
      check(f.snapshot(bill) === before && diskSnapshot([bill.id]) === beforeFiles,
        `A refused ${method} changed an invoice or wrote a print copy`);
    }
  }
}

async function workflow(s) {
  requirePoppler('pdftotext', 'pdfinfo');
  const physician = createOwnedBillingPhysician(s);
  const context = await captureNativeInvoiceContext(s, physician);
  const fixtures = ownedBills(s, physician, context);
  fixtures.preserveSentinel();
  const directory = scratchDir();
  s.cleanup(() => fs.rmSync(directory, { recursive: true, force: true }));
  const steps = stepRunner(s, { name: NAME, stepCount: STEPS });
  await steps.run('7154-C1 payment refunds, deletion ordering and reconciled balance', () => paymentAndRefund(s, fixtures));
  await steps.run('7154-C2 invoice PDF text and stored Bill-To', () => billToPdf(s, fixtures, directory));
  await steps.run('7154-C3 status report item totals and RA-filtered count', () => statusRowsAndTotals(s, fixtures, context));
  await steps.run('7154-C5 Payments Received window and recorded payment types', () => paymentsReceived(s, fixtures, context));
  await steps.run('7154-C8 status report type filter and one-row Action selection', () => statusSelection(s, fixtures, context));
  await steps.run('7154-F1 Save & settle refuses a bad-debt bill', () => badDebtSettlement(s, fixtures));
  await steps.run('7154-F2 payments cannot be recorded or removed on invalid bill states', () => statusRefusals(s, fixtures));
  await steps.run('7154-date a payment date that does not exist is neither sent nor recorded', () => impossiblePaymentDate(s, fixtures));
  await steps.run('7154-F3 committed payment removal names the payment in the audit log', () => paymentDeletionAudit(s, fixtures));
  await steps.run('7154-F6 invoice list print applies its selection limit and prints two', () => bulkPrint(s, fixtures, context, directory));
  await steps.run('7154-F8 invoice print forms and actions require POST', () => printMethodContract(s, fixtures, context));
  steps.finish();
}

if (require.main === module) runWorkflow(NAME, workflow, { openPatient: true, openMaster: true });
module.exports = { workflow };
