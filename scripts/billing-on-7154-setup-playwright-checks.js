#!/usr/bin/env node
/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
/**
 * Ontario reporting and billing setup regressions for #7154.
 * Runs against an installed, disposable CARLOS EMR with owned FAKE fixtures.
 * GST control is clinic-wide and requires exclusive execution.
 * @since 2026-12-10
 */
'use strict';

const { randomInt, randomBytes } = require('node:crypto');
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { revealAuditLink } = require('./lib/playwright-link-audit');
const { runWorkflow } = require('./lib/workflow-session');
const { throwawayLoginFixture } = require('./lib/throwaway-login-fixture');
const { openOntarioBillForm } = require('./lib/billing-on-bill-form');
const { chooseBillingPhysician, removeBill, seedAppointment } = require('./lib/gap-billing-support');
const { retainFixtures, hasUncertainWrites } = require('./lib/uncertain-server-writes');
const { CheckFailure, stepRunner, check } = require('./lib/billing-on-step-runner');
const { openAdmin, adminFrame, navigates } = require('./billing-on-admin-config-playwright-checks');
const { seedOwnedBill } = require('./billing-on-invoice-third-party-playwright-checks');
const { createBillingFixture } = require('./billing-on-ohip-simulation-report-playwright-checks');
const { restoreGst } = require('./billing-on-issue-7141-playwright-checks');
const { stepD8 } = require('./lib/billing-on-bonus-indicator-check');

const NAME = 'billing-on-7154-setup';
const ON = '/billing/CA/ON/';
const STATUS = ON + 'ViewBillingONStatus';
const PRIVATE_CODE = ON + 'ViewBillingONEditPrivateCode';
const EDIT_FEE = ON + 'AddEditServiceCode';
const FORMS = ON + 'ManageBillingform';
const BILL_TYPE = ON + 'ManageBillingformBilltype';
const ADD_FORM = ON + 'DbManageBillingformAdd';
const FAVOURITE = ON + 'ViewBillingONFavourite';
const REVIEW = ON + 'ViewBillingONReview';
const VISIT = '/oscarReport/ViewOscarReportVisitControl';
const GST_ROWS = 'SELECT id, gstFlag, gstPercent FROM gstControl ORDER BY id';
const GST_WARNING = 'Enter the GST percent as a whole number, for example 5 or 13. Nothing was saved.';
const BILL_TYPE_WARNING = 'The bill type could not be loaded. Reload the page and try again.';
const SERVICE_TYPE_WARNING = 'Service Type ID must be 1 to 3 letters or digits.';
const REGISTRY_WARNING = "The diagnostic code you chose to add to the patient's disease registry is not one the clinic offers, or is not an ICD-9 code. Nothing was saved.";
const fixedDates = ['2026-02-01', '2026-02-28'];
const fixedDateFields = ['#xml_vdate', '#xml_appointment_date'];
const asJson = JSON.stringify;
const tidy = text => text.replace(/\s+/g, ' ').trim();
const exactRows = (a, b) => asJson(a) === asJson(b);

function fixtureId(id) {
  check(/^[1-9]\d*$/.test(id), 'The owned fixture could not be created');
  return id;
}

async function pageAt(s, route) {
  const page = await s.context.newPage();
  const response = await h.gotoApp(page, s.config.baseUrl, route);
  check(response && response.ok(), 'The billing workflow could not be opened');
  await h.assertNotErrorPage(page, 'billing setup');
  return page;
}

async function fillRange(frame, dates) {
  for (let index = 0; index < fixedDateFields.length; index++) {
    const field = frame.locator(fixedDateFields[index]);
    await field.fill(dates[index]);
    await field.press('Tab');
    check(await field.inputValue() === dates[index], 'The report did not keep the chosen date');
  }
}

async function nativePost(page, route, submit) {
  const response = page.waitForResponse(candidate =>
    candidate.request().method() === 'POST' && new URL(candidate.url()).pathname.endsWith(route));
  response.catch(() => {});
  await submit();
  return response;
}

function unused(sql, query, candidates, failure) {
  for (const candidate of candidates) {
    if (sql.value(query, [candidate]) === '0') return candidate;
  }
  check(false, failure);
}

function* feeCandidates(prefix = 'Y') {
  const origin = randomInt(100, 900);
  for (let attempt = 0; attempt < 800; attempt++) {
    yield prefix + String(100 + (origin - 100 + attempt) % 800) + 'A';
  }
}

function throwaway(s, marker = 'FAKE-PW' + randomBytes(8).toString('hex')) {
  const fixture = throwawayLoginFixture({
    sql: s.sql, marker, provider: s.provider, testUser: s.config.testUser,
  });
  s.cleanup(() => fixture.cleanup());
  fixture.create();
  return fixture;
}

async function stepC4(s) {
  const { sql, patient } = s;
  const bills = [
    { payProgram: 'PAT', status: 'P', date: '2026-02-28', hour: '14:30:00', amount: '41.50', gst: '1.50' },
    { payProgram: 'PAT', status: 'P', date: '2026-02-12', hour: '08:00:00', amount: '52.75', gst: '2.75', duplicate: true },
    { payProgram: 'PAT', status: 'D', date: '2026-02-10', hour: '08:00:00', amount: '63.25', gst: '3.25' },
    { payProgram: 'HCP', status: 'P', date: '2026-02-10', hour: '08:00:00', amount: '74.25', gst: '4.25' },
  ].map(fixture => {
    const bill = seedOwnedBill(s, { ...fixture, code: 'A007A', fee: fixture.amount });
    const extensions = [['provider_no', bill.provider], ['gst', fixture.gst], ['total', fixture.amount]];
    if (fixture.duplicate) extensions.push(['provider_no', bill.provider]);
    for (const [key, value] of extensions) {
      sql.execute(`INSERT INTO billing_on_ext (billing_no, demographic_no, key_val, value, date_time, status)
        VALUES (?, ?, ?, ?, ?, '1')`, [bill.headerId, patient, key, value, fixture.date + ' ' + fixture.hour]);
    }
    return bill;
  });
  check(bills.every(bill => bill.provider === bills[0].provider), 'The GST report bills do not share a provider');
  const admin = await openAdmin(s);
  const frame = await adminFrame(admin, '/admin/GstReport', 'form[name="gstform"]');
  await fillRange(frame, fixedDates);
  await frame.locator('select[name="providerview"]').selectOption(bills[0].provider);
  await navigates(admin, frame, frame.locator('form[name="gstform"] input[type="submit"]'));
  const triples = await frame.locator('table.table tr').evaluateAll((rows, id) => rows
    .filter(row => row.cells[1]?.textContent.trim() === id)
    .map(row => [...row.cells].slice(3).map(cell => cell.textContent.trim())), patient);
  const expected = [['1.50', '40.00', '41.50'], ['2.75', '50.00', '52.75']];
  const count = triple => triples.filter(row => exactRows(row, triple)).length;
  check(triples.length === 2 && expected.every(triple => count(triple) === 1),
    'GST report owned rows: end-date bill ' + count(expected[0]) + ', duplicate-provider bill ' + count(expected[1])
    + ', deleted bill ' + count(['3.25', '60.00', '63.25']) + ', HCP bill ' + count(['4.25', '70.00', '74.25']));
}

async function reportEA(page, provider) {
  await page.locator('#statusTypeRejected').check();
  await page.locator('select[name="providerview"]').selectOption(provider);
  await fillRange(page, fixedDates);
  await ui.clickAndAwaitReload(page, page.locator('form[name="serviceform"] input[name="Submit"][value="Create Report"]'));
  await page.locator('#rejectTbl').waitFor();
}

function* unusedBillingNumbers() {
  for (let attempt = 0; attempt < 30; attempt++) yield String(randomInt(600000, 800000));
}

/** Make an owned synthetic provider visible in the cached billing roster until the check finishes. */
async function withOwnedBillingRosterProvider(s, run) {
  const { sql } = s;
  const marker = 'FAKE-PW' + randomBytes(8).toString('hex');
  const { providerNo: provider } = throwaway(s, marker);
  const ohip = unused(sql, 'SELECT COUNT(*) FROM provider WHERE ohip_no=?',
    unusedBillingNumbers(), 'No unused synthetic billing OHIP number');
  const archiveRows = () => sql.rows('SELECT id FROM providerArchive WHERE provider_no=? AND last_name=? ORDER BY id',
    [provider, marker]).map(([id]) => fixtureId(id));
  const auditWhere = "provider_no=? AND action='AccountAccess.revoke' AND content='PROVIDER_DEACTIVATED' AND contentId=?";
  const auditArgs = [s.provider, `providerNo=${provider} sessions=0 soap=0 oauth=0`];
  const auditRows = () => sql.rows('SELECT id FROM log WHERE ' + auditWhere, auditArgs).map(([id]) => fixtureId(id));
  check(sql.value('SELECT COUNT(*) FROM providerArchive WHERE provider_no=?', [provider]) === '0'
    && auditRows().length === 0, 'Billing fixture provider number already has a provider history or revocation audit');
  const archives = new Set();
  let audit;
  s.cleanup(() => {
    check(sql.value('SELECT COUNT(*) FROM provider WHERE provider_no=? AND last_name=?', [provider, marker]) === '1',
      'Billing fixture provider ownership changed before history cleanup');
    check(exactRows(archiveRows(), [...archives]) && exactRows(auditRows(), audit ? [audit] : []),
      'Billing fixture provider history or revocation audit changed before cleanup');
    for (const id of archives) sql.execute('DELETE FROM providerArchive WHERE id=? AND provider_no=? AND last_name=?',
      [id, provider, marker]);
    if (audit) sql.execute('DELETE FROM log WHERE id=? AND ' + auditWhere, [audit, ...auditArgs]);
    check(archiveRows().length === 0 && auditRows().length === 0, 'Billing fixture provider history or revocation audit remained');
  });

  // Both native writes invalidate the active-provider cache. A direct SQL change leaves All
  // Providers stale for up to five minutes, even when the single-provider query sees the row.
  async function saveOwnedProvider(retire) {
    const editor = await pageAt(s, '/admin/ViewProviderUpdateProvider?keyword=' + encodeURIComponent(provider));
    const form = editor.locator('form[name="updatearecord"]');
    check(await form.locator('[name="provider_no"]').inputValue() === provider
      && await form.locator('[name="last_name"]').inputValue() === marker
      && await form.locator('#statusActive').isChecked(), 'Billing fixture provider editor did not load the owned active provider');
    await form.locator('[name="ohip_no"]').fill(retire ? '' : ohip);
    await form.locator('[name="xml_p_specialty_code"]').fill('00');
    await form.locator('[name="xml_p_billinggroup_no"]').fill('0000');
    if (retire) await form.locator('#statusInactive').check();
    try {
      const response = await nativePost(editor, '/admin/ProviderUpdate', () => form.locator('input[type="submit"]').click());
      check(await response.finished() === null && response.ok(), 'Billing fixture provider update did not acknowledge the submitted form');
      check(/Update a Provider Record Successfully/i.test(await editor.locator('h2').innerText()),
        'Billing fixture provider update did not display its success confirmation');
      check(sql.value("SELECT COUNT(*) FROM provider WHERE provider_no=? AND last_name=? AND status=? AND COALESCE(ohip_no,'')=?",
        [provider, marker, retire ? '0' : '1', retire ? '' : ohip]) === '1', 'Billing fixture provider update did not persist its exact state');
      const created = archiveRows().filter(id => !archives.has(id));
      check(created.length === 1, 'Billing fixture provider update did not archive exactly the owned previous state');
      archives.add(created[0]);
      if (retire) {
        const ids = auditRows();
        check(ids.length === 1, 'Billing fixture provider deactivation did not record the owned revocation');
        [audit] = ids;
      }
    } catch (error) {
      retainFixtures(s.context);
      throw error;
    } finally {
      await editor.close();
    }
  }
  await saveOwnedProvider(false);
  try {
    return await run({ providerNo: provider, ohip });
  } finally {
    try {
      if (!hasUncertainWrites(s.context)) await saveOwnedProvider(true);
    } catch (error) {
      retainFixtures(s.context);
      throw error;
    }
  }
}

async function stepC6(s) {
  const { sql } = s;
  const { all, single } = await withOwnedBillingRosterProvider(s, async ({ providerNo: provider, ohip }) => {
    const unknown = unused(sql, 'SELECT COUNT(*) FROM provider WHERE ohip_no=?',
      Array.from(unusedBillingNumbers()).filter(candidate => candidate !== ohip), 'No unused EA OHIP number');
    const reportName = s.marker.slice(-16);
    const [ownBill, unknownBill] = [1, 2].map(() => seedOwnedBill(s, {
      payProgram: 'HCP', status: 'B', date: '2026-02-12', code: 'A007A', fee: '21.00',
    }));
    const [ownId, unknownId] = [[ownBill.headerId, ohip], [unknownBill.headerId, unknown]].map(([id, number]) =>
      fixtureId(sql.insertId(`INSERT INTO billing_on_eareport
        (providerohip_no, group_no, specialty, process_date, billing_no, code, fee, unit, code_date, report_name, status)
        VALUES (?, '0000', '00', '2026-02-12', ?, 'A007A', '21.00', '1', '2026-02-12', ?, 'N')`, [number, id, reportName])));
    const page = await pageAt(s, STATUS);
    const rowCount = id => page.locator(`#rejectTbl #BillingErrorRow_${id}`).count();

    await reportEA(page, 'all');
    const all = [await rowCount(ownId), await rowCount(unknownId)];
    await reportEA(page, provider);
    const single = [await rowCount(ownId), await rowCount(unknownId)];
    return { all, single };
  });
  check(exactRows(single, [1, 0]), 'The unchanged single-provider EA search did not show its own report alone');
  check(exactRows(all, [1, 0]),
    'All Providers EA search returned ' + all[0] + ' active-provider rows and ' + all[1] + ' unknown-provider rows');
}

async function stepC10(s) {
  const { sql, marker } = s;
  const { providerNo: provider } = throwaway(s);
  const appointmentNo = seedAppointment({ ...s, provider }, { time: '17:00:00', tag: 'Visit Report' });
  const report = fixtureId(sql.insertId(`INSERT INTO reportprovider (provider_no, team, action, status)
    VALUES (?, ?, 'visitreport', 'A')`, [provider, marker.slice(-10)]));
  s.cleanup(() => {
    sql.execute('DELETE FROM reportprovider WHERE id=? AND provider_no=? AND team=?', [report, provider, marker.slice(-10)]);
    check(sql.value('SELECT COUNT(*) FROM reportprovider WHERE id=?', [report]) === '0', 'The visit report provider fixture remained');
  });
  const visitDate = '2004-09-12';
  const lkDate = '2004-09-19';
  check(sql.value('SELECT COUNT(*) FROM billing_on_cheader1 WHERE billing_date IN (?, ?)', [visitDate, lkDate]) === '0',
    'The isolated visit-report dates must start empty');
  for (const [date, type, facility, appointment] of [
    [visitDate, '', '1972', appointmentNo], [visitDate, '02', '1972', appointmentNo], [lkDate, '02', null, 0],
  ]) {
    const bill = seedOwnedBill(s, { payProgram: 'HCP', status: 'B', date, code: 'A007A', fee: '21.00' });
    sql.execute(`UPDATE billing_on_cheader1 SET visittype=?, facilty_num=?, appointment_no=?, apptProvider_no=?, creator=?
      WHERE id=? AND demographic_no=?`, [type, facility, appointment, provider, provider, bill.headerId, s.patient]);
  }
  const admin = await openAdmin(s);
  const link = admin.locator('a.contentLink.defaultvisitreport');
  const panel = admin.locator('#dynamic-content');
  const reportEndpoint = new URL(h.appUrl(s.config.baseUrl, VISIT));
  const matchesReport = reply => {
    const url = new URL(reply.url());
    return reply.request().resourceType() === 'xhr' && reply.request().method() === 'GET'
      && url.origin === reportEndpoint.origin && url.pathname === reportEndpoint.pathname;
  };
  await revealAuditLink(admin, link, 20000);
  const [initial] = await Promise.all([admin.waitForResponse(matchesReport), link.click()]);
  check(initial.ok(), 'Administration could not open the Visit Report');
  await panel.locator('#visitForm').waitFor({ state: 'visible' });

  const outcomes = [];
  for (const [key, date] of [['Vr', visitDate], ['Lk', lkDate]]) {
    await panel.locator(`#reportAction${key}`).check();
    if (key === 'Vr') await panel.locator('#providerview').selectOption(provider);
    await fillRange(panel, [date, date]);
    const [response] = await Promise.all([
      admin.waitForResponse(matchesReport), panel.locator('#visitForm button[type="submit"]').click(),
    ]);
    const fields = new URL(response.url()).searchParams;
    check(fields.get('reportAction') === key.toLowerCase() && fields.get('xml_vdate') === date
      && fields.get('xml_appointment_date') === date && (key === 'Vr'
        ? fields.get('providerview') === provider : !fields.has('providerview')),
    'Administration submitted different Visit Report criteria');
    if (!response.ok()) {
      await panel.locator('.carlos-admin-request-failed').waitFor({ state: 'visible' });
      outcomes.push(key === 'Vr' ? 'Visit Report returned an error for a blank visit type' : 'Larry Kain report returned an error');
      continue;
    }
    // Each result embeds its service-date criteria, including when the report has no rows.
    // Waiting for the new date prevents reading the preceding report before the shell replaces it.
    await panel.locator('#visitReportPrintCriteria').filter({ hasText: date }).waitFor({ state: 'attached' });
    if (key === 'Vr') {
      const rows = await panel.locator('tr').evaluateAll((trs, identity) => trs
        .filter(row => row.cells[0]?.textContent.trim() === identity.team
          && row.cells[1]?.textContent.trim().startsWith(identity.provider + ' '))
        .map(row => [...row.cells].slice(2).map(cell => cell.textContent.trim())), { team: marker.slice(-10), provider });
      if (!exactRows(rows, [['0','0','1','0','0','0','0','0','1','0','0','0']])) outcomes.push('Visit Report did not count only the valid visit for both provider columns');
    } else {
      const other = panel.getByText('All Other Visists', { exact: true }).locator('xpath=following-sibling::dd[1]/span');
      if (await other.count() !== 1 || tidy(await other.textContent()) !== '1') outcomes.push('Larry Kain Other did not count the claim with a null facility');
    }
  }
  check(outcomes.length === 0, outcomes.join(' / '));
}

const feeRows = `SELECT billingservice_no, description, value, percentage, DATE(billingservice_date), gstFlag
  FROM billingservice WHERE service_code=? ORDER BY billingservice_no`;
function seedFee(s, { code, date, description, fee = '18.20', percentage = '', gst = false }) {
  const { sql, marker } = s;
  const descriptionWithMarker = marker + ' ' + description;
  const id = fixtureId(sql.insertId(`INSERT INTO billingservice
    (service_compositecode, service_code, description, value, percentage, billingservice_date, specialty, region,
      anaesthesia, termination_date, sliFlag, gstFlag) VALUES ('', ?, ?, ?, ?, ?, '', 'ON', '00', '9999-12-31', 0, ?)`,
  [code, descriptionWithMarker, fee, percentage, date, gst]));
  s.cleanup(() => {
    sql.execute('DELETE FROM billingservice WHERE billingservice_no=? AND service_code=? AND LOCATE(?, description)=1', [id, code, marker]);
    check(sql.value('SELECT COUNT(*) FROM billingservice WHERE billingservice_no=?', [id]) === '0', 'The owned service fee row remained');
  });
  return id;
}

async function savePrivateCode(admin, frame, { code, date, gstFlag }) {
  const form = frame.locator('form[name="baseurl"]');
  let response;
  const dialogs = await h.withExpectedDialogs(admin, async () => {
    response = await nativePost(admin, ON + 'BillingONPrivateCodeSave',
      () => navigates(admin, frame, form.getByRole('button', { name: 'Save', exact: true })));
  });
  check(dialogs.length === 1 && dialogs[0].type === 'confirm', 'Private code Save did not submit its confirmation');
  check(response?.ok(), 'Private code Save did not return a successful response');
  const posted = new URLSearchParams(response.request().postData());
  check(posted.get('searchedCode') === code.slice(1) && posted.get('service_code') === code.slice(1)
    && posted.get('billingservice_date') === date && posted.get('gstFlag') === gstFlag, 'Private code Save did not send the selected code, issue date and GST flag');
  const notice = tidy(await form.locator('.alert').textContent());
  check(notice.startsWith(code + ' is updated.'), 'Private code Save did not report an update');
}

async function stepD1(s) {
  const { sql } = s;
  function* privateCandidates() {
    for (let attempt = 0; attempt < 50; attempt++) yield '_X' + String(randomInt(100, 999));
  }
  const code = unused(sql, 'SELECT COUNT(*) FROM billingservice WHERE service_code=?', privateCandidates(), 'No unused private code');
  const date = '2026-01-15';
  const description = 'GST private fee';
  const fee = '18.20';
  // Private-code Add and Save both store a fixed zero percentage for dollar fees.
  const percentage = '0.00';
  const id = seedFee(s, { code, date, description, fee, percentage, gst: true });
  const admin = await openAdmin(s);
  const frame = await adminFrame(admin, PRIVATE_CODE, 'form[name="baseurl"]');
  const form = frame.locator('form[name="baseurl"]');
  const select = async () => {
    await form.locator('input[name="service_code"]').fill(code.slice(1));
    await navigates(admin, frame, form.getByRole('button', { name: 'Search', exact: true }));
  };
  await select();
  const day = form.locator('#billingservice_date');
  const box = form.locator('#gstCheck');
  const stored = () => sql.rows(feeRows, [code]);
  const original = stored();
  check(exactRows(original, [[id, s.marker + ' ' + description, fee, percentage, date, '1']]),
    'The owned private GST fixture did not match the stored private-code fields');
  const shown = await day.inputValue();
  const picked = await day.evaluate(input => {
    const calendar = input._flatpickr;
    return calendar?.selectedDates.length ? calendar.formatDate(calendar.selectedDates[0], 'Y-m-d') : '';
  });
  const checked = await box.isChecked();
  const flag = await form.locator('#gstFlag').inputValue();
  // Continue the legacy round trip when its missing date blocks ordinary Save.
  if (shown !== date) await ui.pickDate(frame, day, date);
  await savePrivateCode(admin, frame, { code, date, gstFlag: flag });
  const after = stored();
  const findings = [];
  if (shown !== date || picked !== date) findings.push('stored issue date appeared blank or wrong');
  if (!checked || flag !== '1') findings.push('stored GST did not appear on');
  if (!exactRows(after, original)) findings.push('saving without re-ticking changed the GST row');
  await select();
  if (await day.inputValue() !== date) await ui.pickDate(frame, day, date);
  // Exercise an actual off transition even when the unfixed page loaded the stored flag unchecked.
  if (!(await box.isChecked())) await box.check();
  await box.uncheck();
  check(await form.locator('#gstFlag').inputValue() === '0', 'Unticking GST did not post zero');
  await savePrivateCode(admin, frame, { code, date, gstFlag: '0' });
  const withoutGst = original.map(row => [...row.slice(0, -1), '0']);
  if (!exactRows(stored(), withoutGst)) findings.push('unticking did not preserve the row and issue date');
  check(findings.length === 0, 'Private code round trip: ' + findings.join(' / '));
}

async function manageForm(admin, frame, value) {
  const form = frame.locator('form[name="serviceform"]');
  await form.locator('select[name="billingform"]').selectOption(value);
  await navigates(admin, frame, form.locator('input[name="Submit"]'));
}

function formRows(sql, typeId) {
  return {
    service: sql.rows('SELECT id, servicetype_name FROM ctl_billingservice WHERE servicetype=? ORDER BY id', [typeId]),
    diagnosis: sql.rows('SELECT id FROM ctl_diagcode WHERE servicetype=? ORDER BY id', [typeId]),
    billType: sql.rows('SELECT servicetype, billtype FROM ctl_billingtype WHERE servicetype=?', [typeId]),
  };
}

function registration(s, typeId, name) {
  const { sql } = s;
  check(Object.values(formRows(sql, typeId)).every(rows => !rows.length), 'The billing form ID is already in use');
  s.cleanup(() => {
    const data = formRows(sql, typeId);
    if (Object.values(data).every(rows => !rows.length)) return;
    check(data.service.length > 0 && data.service.every(row => row[1] === name),
      'The billing form baseline changed ownership before cleanup');
    sql.transaction([
      { query: 'DELETE FROM ctl_billingtype WHERE servicetype=?', parameters: [typeId] },
      { query: 'DELETE FROM ctl_diagcode WHERE servicetype=?', parameters: [typeId] },
      { query: 'DELETE FROM ctl_billingservice WHERE servicetype=? AND servicetype_name=?', parameters: [typeId, name] },
    ]);
    check(Object.values(formRows(sql, typeId)).every(rows => !rows.length), 'The owned billing form rows remained');
  });
}

function seedForm(s, typeId, name, billType) {
  registration(s, typeId, name);
  s.sql.transaction([
    { query: `INSERT INTO ctl_billingservice (servicetype_name, servicetype, service_code, service_group_name, service_group, status, service_order)
        VALUES (?, ?, 'A007A', 'FAKE Group One', 'Group1', 'A', 1)`, parameters: [name, typeId] },
    { query: 'INSERT INTO ctl_billingtype (servicetype, billtype) VALUES (?, ?)', parameters: [typeId, billType] },
  ]);
}

async function stepD4(s) {
  const { sql } = s;
  const reserved = ['ABCD'];
  for (let attempt = 0; attempt < 100 && reserved.length < 3; attempt++) {
    const typeId = randomInt(1296, 46656).toString(36).toUpperCase();
    if (!reserved.includes(typeId) && Object.values(formRows(sql, typeId)).every(rows => !rows.length)) reserved.push(typeId);
  }
  check(reserved.length === 3, 'Could not find two unused billing service type IDs');
  const [invalid, typeA, typeB] = reserved;
  const formName = 'A&B #1';
  seedForm(s, typeA, formName, 'ODP');
  seedForm(s, typeB, s.marker + ' alternate', 'WCB');
  registration(s, invalid, s.marker);
  const admin = await openAdmin(s);
  const frame = await adminFrame(admin, FORMS, 'form[name="serviceform"]');
  await manageForm(admin, frame, '000');
  const link = frame.getByRole('link', { name: formName, exact: true });
  const panel = frame.locator('#manage_type');
  const fields = panel.locator('select[name="billtype_new"]');
  const matches = url => url.pathname.endsWith(BILL_TYPE);
  const first = admin.waitForResponse(response => matches(new URL(response.url())));
  first.catch(() => {});
  await link.click();
  const loaded = await first;
  await loaded.finished();
  const url = new URL(loaded.url());
  const observations = [];
  if (!loaded.ok() || url.searchParams.get('type_name') !== formName || url.searchParams.get('type_id') !== typeA) {
    observations.push('the form name including ampersand and hash was not sent intact');
  } else {
    await fields.waitFor();
    if (await fields.inputValue() !== 'ODP') observations.push('Manage loaded the wrong bill type');
  }
  for (const status of [500, 403]) {
    const syntheticBody = 'FAKE billing form load failure ' + status;
    const hit = async route => {
      check(route.request().method() === 'GET', 'Loading bill type unexpectedly used a write method');
      await route.fulfill({ status, body: syntheticBody, contentType: 'text/plain' });
    };
    await admin.route(matches, hit);
    try {
      // The old page replaces the panel with the server response. The candidate
      // writes its own translated notice. Wait for either completed outcome.
      const response = admin.waitForResponse(candidate => matches(new URL(candidate.url())) && candidate.status() === status);
      response.catch(() => {});
      const beforeResponses = s.recorder.badResponses.length;
      const beforeConsole = s.recorder.consoleIssues.length;
      await panel.evaluate(element => { element.textContent = ''; });
      await link.click();
      const answered = await response;
      await frame.waitForFunction(body => {
        const panel = document.getElementById('manage_type');
        return panel.textContent.includes(body) || panel.textContent.length > 0;
      }, syntheticBody);
      const shown = tidy(await panel.innerText());
      const responseIndex = s.recorder.badResponses.findIndex((entry, index) =>
        index >= beforeResponses && entry.url === answered.url() && entry.method === 'GET' && entry.status === status);
      if (responseIndex >= 0) s.recorder.badResponses.splice(responseIndex, 1);
      const consoleIndex = s.recorder.consoleIssues.findIndex((entry, index) =>
        index >= beforeConsole && entry.location?.url === answered.url()
        && entry.text.startsWith('Failed to load resource: the server responded with a status of ' + status + ' ('));
      if (consoleIndex >= 0) s.recorder.consoleIssues.splice(consoleIndex, 1);
      if (shown !== BILL_TYPE_WARNING) observations.push('HTTP ' + status + ' did not show the bill-type notice');
    } finally {
      await admin.unroute(matches, hit);
    }
  }
  const form = frame.locator('form[name="servicetypeform"]');
  await form.locator('input[name="type"]').fill(s.marker);
  for (const group of ['group1', 'group2', 'group3']) {
    await form.locator(`input[name="${group}"]`).fill(s.marker + ' ' + group);
  }
  await form.locator('select[name="billtype"]').selectOption('ODP');
  // Exercise server validation using the real protected form. The only test
  // override is the observed HTML field length limit.
  await form.locator('input[name="typeid"]').evaluate((input, value) => { input.value = value; }, invalid);
  const [post] = await Promise.all([
    admin.waitForResponse(response => response.request().method() === 'POST' && new URL(response.url()).pathname.endsWith(ADD_FORM)),
    navigates(admin, frame, form.locator('input[name="addForm"]')),
  ]);
  check(new URLSearchParams(post.request().postData()).get('typeid') === invalid, 'The Manage Form POST did not carry the test value');
  const rejected = tidy(await frame.locator('body').innerText()).includes(SERVICE_TYPE_WARNING);
  const unchanged = Object.values(formRows(sql, invalid)).every(rows => !rows.length);
  if (!rejected || !unchanged) observations.push('the long type ID ' + (unchanged ? 'did not show its refusal' : 'created configuration rows'));
  check(observations.length === 0, observations.join(' / '));
}

async function stepD5(s) {
  const { sql } = s;
  const snapshot = sql.rows(GST_ROWS);
  check(snapshot.length > 0, 'The installed GST configuration fixture is missing');
  s.cleanup(() => restoreGst(sql, snapshot));
  // Use the visible stored rate as a control and ensure all test rates would
  // make distinguishable changes if accepted.
  const control = snapshot[0][2] === '9' ? '8' : '9';
  sql.transaction(snapshot.map(([id]) => ({ query: 'UPDATE gstControl SET gstPercent=? WHERE id=?', parameters: [control, id] })));
  const testState = sql.rows(GST_ROWS);
  const admin = await openAdmin(s);
  const frame = await adminFrame(admin, '/admin/GstControl', '#gstPercent');
  const rate = frame.getByLabel('GST:', { exact: true });
  const failures = [];
  // A three-character input limit used to turn pasted invalid rates into valid ones.
  const invalidRates = ['5.5', '-1', '101', '100.5', '1000', ' 13.5'];
  for (const value of [...invalidRates, ' 100 ', '13']) {
    const rejected = invalidRates.includes(value);
    const expected = rejected ? control : value.trim();
    await rate.fill(value);
    if (await rate.inputValue() !== value) {
      failures.push('The page changed ' + JSON.stringify(value) + ' before submission');
    }
    await navigates(admin, frame, frame.locator('input[type="submit"][value="save"]'));
    const errors = frame.locator('#gstControlErrors');
    const correctFeedback = rejected
      ? await errors.count() === 1 && tidy(await errors.innerText()).includes(GST_WARNING)
      : await errors.count() === 0;
    const desired = testState.map(([id, flag]) => [id, flag, expected]);
    const seen = sql.rows(GST_ROWS);
    if (!exactRows(seen, desired) || !correctFeedback || await rate.inputValue() !== expected) {
      failures.push(value + ' displayed/recorded an unexpected rate or refusal (stored ' + (seen[0]?.[2] || 'none') + ')');
    }
    if (rejected && !exactRows(seen, testState)) restoreGst(sql, testState);
  }
  check(failures.length === 0, failures.join(' / '));
}

async function searchFee(admin, frame, code) {
  await frame.locator('input[name="service_code"]').fill(code);
  await navigates(admin, frame, frame.getByRole('button', { name: 'Search', exact: true }));
}

async function saveFee(admin, frame, button) {
  const control = frame.getByRole('button', { name: button, exact: true });
  check(await control.count() === 1, 'The service fee form did not offer ' + button);
  let failure;
  const dialogs = await h.withExpectedDialogs(admin, async () => {
    try { await navigates(admin, frame, control); } catch (error) { failure = error; }
  });
  if (typeof failure?.exitCode === 'number') throw failure;
  check(dialogs.length === 1 && dialogs[0].type === 'confirm', 'The service fee ' + button + ' did not show one confirmation');
  if (failure) throw failure;
}

async function stepD6(s) {
  const failures = [];
  for (const [label, run] of [['The older service fee save', editOlderFee], ['The same-date service fee retry', retryExistingFee]]) {
    try {
      await run(s);
    } catch (error) {
      if (error instanceof CheckFailure) failures.push(error.message);
      else if (error?.name === 'TimeoutError') failures.push(label + ' timed out');
      else throw error;
    }
  }
  check(failures.length === 0, failures.join(' / '));
}

async function editOlderFee(s) {
  const { sql, marker } = s;
  const [oldDate, newDate] = ['2025-01-11', '2026-04-11'];
  const code = unused(sql, 'SELECT COUNT(*) FROM billingservice WHERE service_code=?', feeCandidates(), 'No unused service fee code');
  const old = seedFee(s, { code, date: oldDate, description: 'older flat fee', fee: '21.00' });
  const newer = seedFee(s, { code, date: newDate, description: 'newer flat fee', fee: '22.00' });
  const before = sql.rows(feeRows, [code]);
  const admin = await openAdmin(s);
  const frame = await adminFrame(admin, EDIT_FEE, 'form#baseurl');
  await searchFee(admin, frame, code);
  await navigates(admin, frame, {
    click: () => frame.locator('select[name="billingservice_no"]').selectOption(old),
  });
  const placed = await frame.locator('#billingservice_date').inputValue() === oldDate;
  const edited = marker + ' edited older flat fee';
  await frame.locator('textarea[name="description"]').fill(edited);
  await saveFee(admin, frame, 'Save');
  const rows = sql.rows(feeRows, [code]);
  const expected = before.map(row => row[0] === old ? [old, edited, ...row.slice(2)] : row);
  if (!placed || !exactRows(rows, expected)) {
    const target = rows.find(row => row[1] === edited)?.[0];
    check(false, target === newer ? 'older-row save overwrote the newest row' : 'older-row save did not edit exactly the chosen row');
  }

  await searchFee(admin, frame, code);
  const selected = frame.locator('select[name="billingservice_no"]');
  await navigates(admin, frame, { click: () => selected.selectOption(old) });
  const date = frame.locator('#billingservice_date');
  const description = frame.locator('textarea[name="description"]');
  const retryDescription = marker + ' date retry on older flat fee';
  await description.fill(retryDescription);
  await date.fill('2026-02-31');
  await saveFee(admin, frame, 'Save');
  check(tidy(await frame.locator('.alert').innerText()).includes('Enter a valid issued date in YYYY-MM-DD format. Nothing was saved.'),
    'February 31 did not show the issued-date refusal');
  check(await selected.inputValue() === old && await date.inputValue() === '2026-02-31'
    && await description.inputValue() === retryDescription && exactRows(sql.rows(feeRows, [code]), expected),
    'February 31 did not retain the typed date, description, and selected older fee without a write');

  await date.fill(oldDate);
  await saveFee(admin, frame, 'Save');
  const retried = expected.map(row => row[0] === old ? [old, retryDescription, ...row.slice(2)] : row);
  check(exactRows(sql.rows(feeRows, [code]), retried), 'Correcting the issued date did not save only the selected older fee');

  await searchFee(admin, frame, code);
  await navigates(admin, frame, { click: () => selected.selectOption(old) });
  const termination = frame.locator('#termination_date');
  const terminationDates = () => sql.rows(
    'SELECT billingservice_no, DATE(termination_date) FROM billingservice WHERE service_code=? ORDER BY billingservice_no', [code]);
  const endDatesBefore = terminationDates();
  await termination.fill('2026-02-31');
  await saveFee(admin, frame, 'Save');
  check(tidy(await frame.locator('.alert').innerText()).includes('Enter a valid termination date.'),
    'February 31 did not show the termination-date refusal');
  check(await selected.inputValue() === old && await termination.inputValue() === '2026-02-31'
    && exactRows(terminationDates(), endDatesBefore),
    'February 31 did not retain the typed termination date and selected older fee without a write');

  await termination.fill('2026-02-28');
  await saveFee(admin, frame, 'Save');
  const changedEndDates = endDatesBefore.map(row => row[0] === old ? [old, '2026-02-28'] : row);
  check(exactRows(terminationDates(), changedEndDates), 'Correcting the termination date did not save only the selected older fee');
}

async function retryExistingFee(s) {
  const { sql, marker } = s;
  const [oldDate, newDate] = ['2025-01-11', '2026-04-11'];
  const percCode = unused(sql, 'SELECT COUNT(*) FROM billingservice WHERE service_code=?', feeCandidates('W'), 'No unused percentage code');
  const limits = () => sql.rows('SELECT DATE(effective_date), min, max FROM billingperclimit WHERE service_code=? ORDER BY effective_date', [percCode]);
  check(limits().length === 0, 'Percentage limit fixture code already exists');
  const percOld = seedFee(s, { code: percCode, date: oldDate, description: 'older premium', fee: '', percentage: '0.25' });
  seedFee(s, { code: percCode, date: newDate, description: 'newer premium', fee: '', percentage: '0.30' });
  const percBefore = sql.rows(feeRows, [percCode]);
  s.cleanup(() => {
    sql.execute('DELETE FROM billingperclimit WHERE service_code=? AND effective_date=?', [percCode, oldDate]);
    check(limits().length === 0, 'The owned percentage limit remained after cleanup');
  });
  const failures = [];
  const admin = await openAdmin(s);
  const frame = await adminFrame(admin, EDIT_FEE, 'form#baseurl');
  await searchFee(admin, frame, percCode);
  const newDescription = marker + ' corrected premium';
  await frame.locator('textarea[name="description"]').fill(newDescription);
  await frame.locator('input[name="value"]').fill('');
  await frame.locator('input[name="percentage"]').fill('1');
  await frame.locator('input[name="min"]').fill('5');
  await frame.locator('input[name="max"]').fill('9');
  const date = frame.locator('#billingservice_date');
  await ui.pickDate(frame, date, oldDate);
  check(await date.inputValue() === oldDate, 'The service fee form did not keep the selected existing issue date');
  await saveFee(admin, frame, 'Add Service Code');
  const error = frame.locator('.alert-danger');
  const warning = await error.count() === 1 && await error.isVisible()
    && tidy(await error.innerText()).includes('The selected Service Code has an entry for this Issue Date.');
  const selected = frame.locator('select[name="billingservice_no"]');
  const retryReady = await selected.count() === 1 && await selected.inputValue() === percOld
    && await frame.locator('input[name="value"]').inputValue() === ''
    && await frame.locator('input[name="min"]').inputValue() === '5'
    && await frame.locator('input[name="max"]').inputValue() === '9'
    && await frame.locator('input[name="percentage"]').inputValue() === '1';
  if (!warning || !retryReady || !exactRows(sql.rows(feeRows, [percCode]), percBefore) || limits().length) {
    failures.push('same-date refusal did not retain the chosen row and typed percentage limits without a write');
  }
  if (retryReady) {
    // A percentage row must be ready to save without manually clearing its stored .00.
    await saveFee(admin, frame, 'Save');
    const editedRows = sql.rows(feeRows, [percCode]);
    const expectedRows = percBefore.map(row => row[0] === percOld
      ? [percOld, newDescription, '.00', '1', oldDate, row[5]] : row);
    if (!exactRows(editedRows, expectedRows) || !exactRows(limits(), [[oldDate, '5', '9']])) {
      failures.push('same-date retry did not save only the chosen fee and its typed limits');
    }
    await searchFee(admin, frame, percCode);
    await navigates(admin, frame, {
      click: () => frame.locator('select[name="billingservice_no"]').selectOption(percOld),
    });
    const reopened = await Promise.all([
      frame.locator('select[name="billingservice_no"]').inputValue(),
      frame.locator('#billingservice_date').inputValue(),
      frame.locator('input[name="value"]').inputValue(),
      frame.locator('input[name="percentage"]').inputValue(),
      frame.locator('input[name="min"]').inputValue(),
      frame.locator('input[name="max"]').inputValue(),
    ]);
    if (!exactRows(reopened, [percOld, oldDate, '', '1', '5', '9'])) {
      failures.push('the older fee selection did not reload its single-character percentage and limits');
    }
    await frame.locator('input[name="max"]').fill('');
    await saveFee(admin, frame, 'Save');
    const explanation = await error.count() === 1 && tidy(await error.innerText()).includes(
      'Enter a percentage and both the minimum and maximum, or leave both limits blank.');
    if (!explanation || !exactRows(sql.rows(feeRows, [percCode]), expectedRows)
      || !exactRows(limits(), [[oldDate, '5', '9']])) {
      failures.push('the partial limit save did not explain the refusal and preserve both fee dates');
    }
    if (explanation) {
      const newerLimit = fixtureId(sql.insertId(
        'INSERT INTO billingperclimit (service_code, min, max, effective_date) VALUES (?, ?, ?, ?)',
        [percCode, '2', '10', newDate]));
      s.cleanup(() => {
        sql.execute('DELETE FROM billingperclimit WHERE id=? AND service_code=? AND effective_date=?', [newerLimit, percCode, newDate]);
        check(sql.value('SELECT COUNT(*) FROM billingperclimit WHERE id=?', [newerLimit]) === '0', 'The newer limit fixture remained');
      });
      await frame.locator('input[name="min"]').fill('6');
      await frame.locator('input[name="max"]').fill('8');
      await ui.pickDate(frame, date, newDate);
      await saveFee(admin, frame, 'Save');
      const refusal = await error.count() === 1 && tidy(await error.innerText()).includes(
        'Another entry for this service code already uses that Issue Date. Choose a different date. Nothing was saved.');
      const retained = refusal && await selected.count() === 1 && await selected.inputValue() === percOld
        && await date.inputValue() === newDate && await frame.locator('input[name="min"]').inputValue() === '6'
        && await frame.locator('input[name="max"]').inputValue() === '8';
      if (!retained || !exactRows(sql.rows(feeRows, [percCode]), expectedRows)
        || !exactRows(limits(), [[oldDate, '5', '9'], [newDate, '2', '10']])) {
        failures.push('moving the selected fee to an occupied issue date did not refuse with both rows and their limits unchanged');
      } else {
        await ui.pickDate(frame, date, oldDate);
        await saveFee(admin, frame, 'Save');
        if (!exactRows(sql.rows(feeRows, [percCode]), expectedRows)
          || !exactRows(limits(), [[oldDate, '6', '8'], [newDate, '2', '10']])) {
          failures.push('the issue-date retry did not update only the selected row limits');
        }
      }
    }
  }
  check(failures.length === 0, failures.join(' / '));
}

function* premiumTailCandidates() {
  for (let index = 1999; index >= 0; index--) {
    yield 'Z' + String(Math.floor(index / 2)).padStart(3, '0') + (index % 2 ? 'B' : 'A');
  }
}

async function stepD7(s) {
  const { sql, marker } = s;
  const codes = [];
  for (const candidate of premiumTailCandidates()) {
    if (sql.value("SELECT COUNT(*) FROM ctl_billingservice_premium WHERE status='A' AND service_code>=?", [candidate]) !== '0') break;
    if (sql.value('SELECT COUNT(*) FROM billingservice WHERE service_code=?', [candidate]) === '0'
      && sql.value('SELECT COUNT(*) FROM ctl_billingservice_premium WHERE service_code=?', [candidate]) === '0') codes.push(candidate);
    if (codes.length === 7) break;
  }
  check(codes.length === 7, 'Seven unused codes after the configured premium list are required for the tail fixture');
  const active = Number(sql.value("SELECT COUNT(*) FROM ctl_billingservice_premium WHERE status='A'"));
  const joined = Number(sql.value("SELECT COUNT(*) FROM ctl_billingservice_premium p JOIN billingservice f ON f.service_code=p.service_code WHERE p.status='A'"));
  // The frozen grid truncates to the last complete group of three before the active-row count.
  const frozenSlots = Math.floor((active + codes.length - 1) / 3) * 3 - joined;
  check(Number.isSafeInteger(frozenSlots) && frozenSlots >= 2,
    'The frozen premium grid has too few slots to show an owned duplicate and omit a later code');
  // Existing premium settings without fee rows leave unused slots in the old grid.
  // Fill them with dated versions of the first owned code so at least one final owned code is omitted.
  const extraVersions = Math.max(1, frozenSlots - codes.length + 1);
  codes.sort();
  for (const [index, code] of codes.entries()) {
    seedFee(s, { code, date: '2025-01-10', description: 'premium list' });
    if (index === 0) {
      for (let version = 0; version < extraVersions; version++) {
        const date = new Date(Date.UTC(2026, 1, 20 + version)).toISOString().slice(0, 10);
        seedFee(s, { code, date, description: 'newer premium list' });
      }
    }
    const id = fixtureId(sql.insertId(`INSERT INTO ctl_billingservice_premium
      (servicetype_name, service_code, status, update_date) VALUES (?, ?, 'A', '2026-02-20')`, [marker, code]));
    s.cleanup(() => {
      sql.execute('DELETE FROM ctl_billingservice_premium WHERE id=? AND service_code=? AND servicetype_name=?', [id, code, marker]);
      check(sql.value('SELECT COUNT(*) FROM ctl_billingservice_premium WHERE id=?', [id]) === '0', 'An owned premium setting remained');
    });
  }
  const admin = await openAdmin(s);
  const frame = await adminFrame(admin, FORMS, 'form[name="serviceform"]');
  await manageForm(admin, frame, '***');
  const selected = await frame.locator('input[type="checkbox"][name^="service"]').evaluateAll((boxes, own) =>
    boxes.map(box => box.value).filter(code => own.includes(code)).sort(), codes);
  const distinct = new Set(selected).size;
  check(exactRows(selected, codes), 'The premium chooser showed ' + selected.length + ' options for seven owned codes, '
    + (codes.length - distinct) + ' missing codes and ' + (selected.length - distinct) + ' duplicate options');
}

async function stepF4(s) {
  const { sql, patient, marker } = s;
  const code = 'ZZZZZ';
  check(sql.value('SELECT COUNT(*) FROM icd9 WHERE icd9=?', [code]) === '0', 'The synthetic registry test code unexpectedly exists');
  check(sql.value(`SELECT COUNT(*) FROM property WHERE name IN ('code_to_add_patientDx','code_to_match_patientDx')
    AND LOCATE(?, value)>0`, [code]) === '0', 'The synthetic registry test code is offered in clinic settings');
  const registry = () => sql.rows('SELECT dxresearch_no, dxresearch_code FROM dxresearch WHERE demographic_no=?', [patient]);
  check(registry().length === 0, 'The owned patient has a registry record before the billing review');
  s.cleanup(() => {
    sql.execute('DELETE FROM dxresearch WHERE demographic_no=? AND dxresearch_code=?', [patient, code]);
    check(registry().length === 0, 'The fixture patient retained a disease registry row');
  });
  const bills = () => sql.rows('SELECT id FROM billing_on_cheader1 WHERE demographic_no=? ORDER BY id', [patient]).map(row => row[0]);
  const before = bills();
  const { providerNo } = createBillingFixture(s);
  s.cleanup(() => {
    check(sql.value('SELECT COUNT(*) FROM demographic WHERE demographic_no=? AND last_name=?', [patient, marker]) === '1',
      'The registry review fixture patient changed ownership before cleanup');
    for (const id of bills().filter(id => !before.includes(id))) removeBill(sql, id);
    check(exactRows(bills(), before), 'The rejected registry review retained a new claim');
  });
  const { page } = await openOntarioBillForm(s, NAME + '-review-form');
  await chooseBillingPhysician(page, providerNo);
  const form = page.locator('#titlesearch');
  await form.locator('input[name="serviceCode0"]').fill('A007A');
  await form.locator('input[name="dxCode"]').fill('250');
  await page.waitForFunction(() => {
    const form = document.querySelector('#titlesearch');
    return form?.querySelector('input[name="CSRF-TOKEN"]')?.value;
  });
  await form.evaluate((element, nonOffered) => {
    element.elements.namedItem('addToPatientDx').value = 'yes';
    element.elements.namedItem('codeMatchToPatientDx').value = nonOffered;
  }, code);
  const [response] = await Promise.all([
    page.waitForResponse(candidate => candidate.request().method() === 'POST' && new URL(candidate.url()).pathname.endsWith(REVIEW)),
    page.waitForNavigation(),
    // The form's submit button is named submit, which shadows the instance method.
    form.evaluate(element => HTMLFormElement.prototype.submit.call(element)),
  ]);
  const parameters = new URLSearchParams(response.request().postData());
  check(parameters.get('addToPatientDx') === 'yes' && parameters.get('codeMatchToPatientDx') === code,
    'The billing review form did not submit the registry test values');
  const matches = registry().filter(row => row[1] === code).length;
  const shown = tidy(await page.locator('body').innerText()).includes(REGISTRY_WARNING);
  check(shown && registry().length === 0 && exactRows(bills(), before),
    matches ? 'Billing review created the unoffered registry row' : 'Billing review did not show the expected registry refusal with untouched billing rows');
}

async function stepF5(s) {
  const { sql, marker, provider } = s;
  const rows = () => sql.rows('SELECT id, provider_no, deleted, service_dx FROM billing_on_favourite WHERE name=?', [marker]);
  check(!rows().length, 'The owned favourite name is already in use');
  s.cleanup(() => {
    sql.execute('DELETE FROM billing_on_favourite WHERE name=?', [marker]);
    check(!rows().length, 'The owned favourite remained after cleanup');
  });
  const { page: bill } = await openOntarioBillForm(s, NAME + '-favourite-bill');
  const owner = await s.popup(bill, bill.locator(`a[onclick*="${FAVOURITE}"]`).first(), NAME + '-favourite-owner');
  await owner.locator('#favName').fill(marker);
  await ui.clickAndAwaitReload(owner, owner.locator('#baseurl').getByRole('button', { name: 'Search', exact: true }));
  await owner.locator('#baseurl input[name="serviceCode"]').first().fill('A007A');
  await owner.locator('#baseurl input[name="serviceUnit"]').first().fill('1');
  await owner.locator('#baseurl input[name="dx"]').fill('250');
  await h.withExpectedDialogs(owner, () => ui.clickAndAwaitReload(owner, owner.locator('#btnSave')));
  const [original] = rows();
  check(original && original[1] === provider && original[2] === '0' && rows().length === 1,
    'Provider A did not save exactly one current favourite');

  const other = throwaway(s);
  check(other.providerNo !== provider, 'The favourite test needs two separate provider accounts');
  const context = await h.newContext(s.context.browser(), s.config);
  context.on('page', page => h.wireStrictPage(page, NAME + '-favourite-other', s.recorder));
  try {
    await h.login(context, { ...s.config, testUser: other.username }, s.recorder);
    const user = { ...s, context };
    const [remove, stale] = await Promise.all([pageAt(user, FAVOURITE), pageAt(user, FAVOURITE)]);
    await Promise.all([remove, stale].map(page => page.locator('#favSelect').selectOption(marker)));
    const click = page => h.withExpectedDialogs(page, () => ui.clickAndAwaitReload(page, page.locator('#btnDelete')));
    await click(remove);
    const first = rows();
    const deleted = exactRows(first, [[original[0], other.providerNo, '1', original[3]]]);
    const success = tidy(await remove.locator('body').innerText()).includes(marker + ' is deleted');
    await click(stale);
    const missing = tidy(await stale.locator('body').innerText()).includes(marker + ' was not found. It may already have been deleted.');
    check(deleted && success && missing && exactRows(rows(), first),
      'Shared favourite: cross-provider deletion ' + (deleted ? 'recorded' : 'left the row active')
      + ', stale removal ' + (missing ? 'reported missing' : 'did not report missing'));
  } finally {
    await context.close();
  }
}

async function workflow(s) {
  const steps = stepRunner(s, { name: NAME, stepCount: 11 });
  for (const [label, work] of [
    ['C4 GST report counts each live third-party bill once through the end date', stepC4],
    ['C6 All Providers EA reports omit unknown providers and keep the specific provider search', stepC6],
    ['C10 Visit Report handles blank visit types and Larry Kain counts missing facilities', stepC10],
    ['D1 private code editing keeps the stored issue date and GST selection', stepD1],
    ['D4 Manage Billing Form loads the named bill type and explains refused requests', stepD4],
    ['D5 GST control refuses invalid input unchanged and saves a whole number', stepD5],
    ['D6 service code Save updates the chosen fee row and retries an existing issue date', stepD6],
    ['D7 the premium chooser lists all seven owned codes once', stepD7],
    ['D8 saved synthetic indicators show cohort counts, exclusions, date intervals and the latest bill', stepD8],
    ['F4 billing review refuses an unoffered registry diagnosis and saves nothing', stepF4],
    ['F5 a colleague can delete a shared favourite and a stale delete says it is missing', stepF5],
  ]) {
    await steps.run('7154-' + label, () => work(s));
  }
  steps.finish();
}

if (require.main === module) runWorkflow(NAME, workflow, { openPatient: true, openMaster: false });
module.exports = { workflow, withOwnedBillingRosterProvider };
