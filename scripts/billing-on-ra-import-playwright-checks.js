#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */

/*
 * Ontario Remittance Advice import, reconciliation reports, settlement and the
 * claims error report upload.
 *
 * User path: Schedule ▸ Administration ▸ Billing ▸ Upload MOH files
 * (BillingONUpload in the #dynamic-content iframe) ▸ choose a synthetic RA file
 * (P…) ▸ Create Report (DocumentUploadServlet → ViewGenRA → ViewOnGenRA);
 * Administration ▸ Billing ▸ Billing Reconciliation (ViewGenRA) ▸ Report
 * (ViewGenRADesc popup), Summary (ViewOnGenRASummary popup ▸ provider ▸ Generate),
 * Error (ViewOnGenRAError popup ▸ provider ▸ Generate), Settle (confirm ▸
 * ViewOnGenRAsettle); Upload MOH files ▸ synthetic claims error report (E…) ▸
 * Create Report (oscarBilling/DocumentErrorReportUpload).
 *
 * Asserts: the import writes one raheader (payable, cheque total, counts, status N)
 * and one radetail per RA item for the owned claims; the reconciliation list,
 * description, summary and error reports show the owned claims and amounts; GET
 * against the settle mutator is refused; the error report writes billing_on_eareport
 * rows for the rejected claim; Settle flips the paid claim to S, leaves the rejected
 * claim billed (B) and marks the RA settled, without a script error.
 *
 * Fixtures: the billing provider/patient fixture of
 * billing-on-ohip-simulation-report plus two submitted (B) claims; the RA payable
 * field and the uploaded file names carry the run marker. Cleanup removes the
 * raheader/radetail/billing_on_premium/billing_on_eareport rows and the uploaded
 * files (DOCUMENT_DIR and the EDT inbox), then the claims and provider. Nothing is
 * sent to MOH/MCEDT.
 *
 * Implements docs/ui-tests/playwright-coverage-plan-2026.08.md §2.7
 * billing-on-ohip-file-cycle (RA and error-report half).
 * Optional RA_DOCUMENT_DIR / RA_EDT_INBOX: the install's DOCUMENT_DIR and ONEDT_INBOX.
 */

const { authenticatedProbe } = require('./lib/authenticated-probe');
const fs = require('node:fs');
const path = require('node:path');
const h = require('./lib/playwright-harness');
const { settleOperations } = require('./graceful-signal-cancellation');
const ui = require('./lib/playwright-ui');
const { runWorkflow } = require('./lib/workflow-session');
const { createBillingFixture, openAdministration, openAdminFrame } = require('./billing-on-ohip-simulation-report-playwright-checks');
const { retireOwnedFile } = require('./lib/owned-file-retirement');

const DEFAULT_DOCUMENT_DIR = '/var/lib/carlos-emr/CarlosDocument/carlos/document';
const DEFAULT_EDT_INBOX = '/var/lib/carlos-emr/CarlosDocument/carlos/onEDTDocs/inbox';
const SERVICE_DATE = '20040512';
const PAYMENT_DATE = '20040615';
const PROCESS_DATE = '20040520';
const RECONCILE_CONFIRM = 'You are about to reconcile the file, are you sure?';

/** Left-justify `value` in a fixed-width field. */
function field(value, width, fill = ' ') {
  const text = String(value);
  h.assert(text.length <= width, `RA field value is wider than ${width}`);
  return text + fill.repeat(width - text.length);
}

function cents(amount, width) {
  return String(Math.round(Number(amount) * 100)).padStart(width, '0');
}

/** A record padded to MOH's 79-character fixed width. */
function record(text) {
  h.assert(text.length <= 79, 'An RA record is longer than 79 characters');
  return field(text, 79);
}

/**
 * A Remittance Advice in the layout BillingOnRaService.importRAFile reads: HR1
 * file header, HR4 claim header + HR5 item per claim, HR6 balance forward, HR7
 * accounting transaction, HR8 message.
 */
function buildRemittance({ owned, marker, claims }) {
  const cheque = claims.reduce((sum, claim) => sum + Number(claim.paid), 0);
  const header = record(`HR1V030${owned.groupNo}${owned.ohipNo}00  ${PAYMENT_DATE}${field(marker, 30)}${cents(cheque, 9)} `);
  h.assert(header.slice(21, 29) === PAYMENT_DATE && header.slice(29, 59).trim() === marker,
    'The synthetic RA header does not match the parser layout');
  const lines = [header];
  claims.forEach((claim, i) => {
    const claimNo = `PW${String(i + 1).padStart(9, '0')}`;
    lines.push(record(`HR4${claimNo}1${owned.ohipNo}00${claim.id.padStart(8, '0')}${field('FAKEPW', 14)}${field('WORK', 5)}ON`
      + `${field(owned.hin, 12)}ZZHCP`));
    lines.push(record(`HR5${claimNo}1${SERVICE_DATE}01${claim.code} ${cents(claim.fee, 6)}${cents(claim.paid, 6)} ${field(claim.error, 2)}`));
  });
  lines.push(record(`HR6${'000000000 '.repeat(4)}`));
  lines.push(record(`HR710C${PAYMENT_DATE}00001000 ${field(`${marker} advance`, 50)}`));
  lines.push(record(`HR8${field(`${marker} remittance message`, 70)}`));
  return { text: `${lines.join('\r\n')}\r\n`, cheque: cheque.toFixed(2) };
}

const ERROR_EXPLANATIONS = [
  'SYNTHETIC SERVICE CODE REJECTION',
  'SECOND EXPLANATION MUST SURVIVE',
  'THIRD EXPLANATION MUST SURVIVE',
  'FOURTH EXPLANATION MUST SURVIVE',
];

/** A Claims Error Report (E…) rejecting two items on one owned claim. */
function buildErrorReport({ owned, claim }) {
  const lines = [
    record(`HX1V03G${' '.repeat(10)}000000${owned.groupNo}${owned.ohipNo}00000${PROCESS_DATE}`),
    record(`HXH${owned.hin}ZZ19800102${claim.id.padStart(8, '0')}HCPP${' '.repeat(29)}VH9E02E03E04E05`),
    record(`HXR${field('PWREG001', 12)}${field('FAKEPW', 9)}${field('WORK', 5)}FON${' '.repeat(32)}R01R02R03R04R05`),
    record(`HXT${claim.code}  ${cents(claim.fee, 6)}01${SERVICE_DATE}250 ${' '.repeat(34)}A3F${' '.repeat(12)}`),
    ...ERROR_EXPLANATIONS.map(message => record(`HX8A3${field(message, 55)}`)),
    record(`HXTA003A  00123401${SERVICE_DATE}250 ${' '.repeat(34)}B01${' '.repeat(12)}`),
    record(`HX9${'0000001'.repeat(2)}00000020000004`),
  ];
  // Header indexes are fixed by the parser; prove the builder honours them.
  h.assert(lines[1].slice(23, 31) === claim.id.padStart(8, '0') && lines[1].slice(64, 67) === 'VH9'
    && lines[2].slice(64, 67) === 'R01' && lines[3].slice(64, 67) === 'A3F',
  'The synthetic error report does not match the parser layout');
  return `${lines.join('\r\n')}\r\n`;
}

function directory(env, fallback) {
  const dir = process.env[env] || fallback;
  h.assert(path.isAbsolute(dir) && fs.statSync(dir).isDirectory(), `${env} must name an existing directory`);
  return fs.realpathSync(dir);
}

/** Administration ▸ Billing ▸ Upload MOH files ▸ choose ▸ Create Report. */
async function uploadMohFile(s, admin, name, text, route) {
  const frame = await openAdminFrame(admin, '/billing/CA/ON/BillingONUpload', 'form#form1');
  await frame.locator('input[name="file1"]').setInputFiles({ name, mimeType: 'text/plain', buffer: Buffer.from(text, 'latin1') });
  // Drain both before returning or throwing, so cleanup never races an import still in flight.
  const [response] = await settleOperations([
    admin.waitForResponse(r => r.request().method() === 'POST' && new URL(r.url()).pathname.endsWith(route), { timeout: 60000 }),
    frame.locator('input[type="submit"][value="Create Report"]').click(),
  ]);
  await frame.waitForURL(url=>url.pathname.endsWith(route),{waitUntil:'load',timeout:60000});
  await frame.waitForLoadState('networkidle');
  return { frame, status: response.status() };
}

/** The reconciliation row of the owned RA (its Payable column carries the marker). */
function raRow(frame, marker) {
  return frame.locator('tbody tr').filter({ hasText: marker });
}

/** Refuse changed/NULL ownership before retiring any remittance child rows. */
function assertOwnedRemittance(sql,{id,name,marker,claimIds,ohipNo}) {
  h.assert(Number.isSafeInteger(id)&&id>0&&claimIds.every(value=>/^[1-9]\d*$/.test(String(value))),'Invalid RA cleanup identity');
  h.assert(sql.value(`SELECT COUNT(*) FROM raheader WHERE raheader_no=${id} AND filename=${h.sqlString(name)} AND TRIM(payable)=${h.sqlString(marker)}`)==='1','RA ownership changed; retain its rows');
  const claims=claimIds.length?claimIds.map(Number).join(','):'0';
  h.assert(sql.value(`SELECT COUNT(*) FROM radetail WHERE raheader_no=${id} AND COALESCE((billing_no IN (${claims}) AND providerohip_no=${h.sqlString(ohipNo)}),0)=0`)==='0','RA has an unexpected claim/provider reference');
}

async function workflow(s, { beforeImport, afterSettlement } = {}) {
  // The supported upload path forwards to ViewGenRA; the retired duplicate
  // must not become a hidden dependency of any exercised UI operation.
  const legacyPath = '/billing/CA/ON/ImportOnRA';
  const legacyRequests = [];
  s.context.on('request', request => {
    if (new URL(request.url()).pathname.endsWith(legacyPath)) legacyRequests.push(request.method());
  });
  const { sql, marker } = s;
  const documentDir = directory('RA_DOCUMENT_DIR', DEFAULT_DOCUMENT_DIR);
  const edtInbox = directory('RA_EDT_INBOX', DEFAULT_EDT_INBOX);
  const hex = marker.slice('FAKE-PW'.length);
  const raName = `PPW${hex}.001`;
  const errorName = `EPW${hex.slice(0, 12)}.001`;
  const fileBytes = new Map();
  for (const dir of [documentDir, edtInbox]) for (const name of [raName, errorName]) {
    h.assert(!fs.existsSync(path.join(dir,name)), 'MOH upload namespace already exists');
  }
  h.assert(sql.value(`SELECT COUNT(*) FROM raheader WHERE filename=${h.sqlString(raName)}`)==='0','RA header namespace already exists');
  const owned = createBillingFixture(s);
  const raIds = () => sql.rows(`SELECT raheader_no FROM raheader WHERE filename=${h.sqlString(raName)}`).map(row => Number(row[0]));
  let raNo, settlementRequest;

  // Runs before the claim/provider cleanups registered by the fixture.
  s.cleanup(() => {
    for (const id of new Set([...raIds(),...(raNo?[raNo]:[])])) {
      assertOwnedRemittance(sql,{id,name:raName,marker,claimIds:owned.headerIds,ohipNo:owned.ohipNo});
      sql.execute(`DELETE FROM billing_on_premium WHERE raheader_no=${id};
        DELETE FROM radetail WHERE raheader_no=${id};
        DELETE FROM raheader WHERE raheader_no=${id} AND filename=${h.sqlString(raName)}`);
    }
    const claimIds = owned.headerIds.length ? owned.headerIds.map(Number).join(',') : '0';
    sql.execute(`DELETE FROM billing_on_eareport WHERE report_name=${h.sqlString(errorName)} AND billing_no IN (${claimIds})`);
    h.assert(raIds().length === 0 && sql.value(`SELECT COUNT(*) FROM billing_on_eareport
      WHERE report_name=${h.sqlString(errorName)}`) === '0', 'Owned RA or error-report rows were not removed');
    for (const dir of [documentDir, edtInbox]) {
      for (const name of [raName, errorName]) {
        const file = path.join(dir, name);
        if (fs.existsSync(file)) {
          h.assert(fileBytes.has(name),'MOH file appeared without an owned upload intent');
          retireOwnedFile(file,bytes=>bytes.equals(fileBytes.get(name)));
        }
        h.assert(!fs.existsSync(file), 'An uploaded MOH file was not removed');
      }
    }
  });

  const fee = { A007A: '34.70', A001A: '21.70' };
  for (const code of Object.keys(fee)) {
    const value = sql.value(`SELECT value FROM billingservice WHERE service_code=${h.sqlString(code)}
      ORDER BY billingservice_date DESC LIMIT 1`);
    if (!/^\d+(\.\d+)?$/.test(value)) throw new h.SkipCheck(`service code ${code} has no fee`);
    fee[code] = Number(value).toFixed(2);
  }
  const isoDate = `${SERVICE_DATE.slice(0, 4)}-${SERVICE_DATE.slice(4, 6)}-${SERVICE_DATE.slice(6)}`;
  const paidClaim = owned.addClaim({ tag: 'PAID', date: isoDate, status: 'B', items: [{ code: 'A007A', fee: fee.A007A }] });
  const rejectedClaim = owned.addClaim({ tag: 'REJECTED', date: isoDate, status: 'B', items: [{ code: 'A001A', fee: fee.A001A }] });
  const raClaims = [
    { id: paidClaim.id, code: 'A007A', fee: fee.A007A, paid: fee.A007A, error: '' },
    { id: rejectedClaim.id, code: 'A001A', fee: fee.A001A, paid: '0.00', error: 'AD' },
  ];
  const remittance = buildRemittance({ owned, marker, claims: raClaims });
  fileBytes.set(raName,Buffer.from(remittance.text,'latin1'));
  fileBytes.set(errorName,Buffer.from(buildErrorReport({owned,claim:raClaims[1]}),'latin1'));
  const statuses = () => [paidClaim, rejectedClaim]
    .map(claim => sql.value(`SELECT status FROM billing_on_cheader1 WHERE id=${claim.id}`)).join('|');
  const extensionState=beforeImport?await beforeImport({owned,paidClaim,rejectedClaim,raClaims,remittance,raName,errorName,documentDir,edtInbox,statuses}):undefined;

  const admin = await openAdministration(s);

  await s.step('Upload MOH files imports the synthetic RA into one raheader and a radetail per owned item', async () => {
    const { frame, status } = await uploadMohFile(s, admin, raName, remittance.text,
      '/servlet/io.github.carlos_emr.DocumentUploadServlet');
    h.assert(status === 200, `The RA upload answered HTTP ${status}`);
    await raRow(frame, marker).first().waitFor({ state: 'visible', timeout: 30000 });
    h.assert(await frame.locator('.alert-danger', { hasText: 'RA import failed' }).count() === 0, 'The page reports a failed RA import');
    const ids = raIds();
    h.assert(ids.length === 1, 'The upload did not create exactly one raheader for the owned file');
    raNo = ids[0];
    h.assert(sql.value(`SELECT CONCAT_WS('|', TRIM(payable), paymentdate, totalamount, records, claims, status)
      FROM raheader WHERE raheader_no=${raNo}`) === `${marker}|${PAYMENT_DATE}|${remittance.cheque}|2|2|N`,
    'The raheader does not carry the payable, payment date, cheque total, counts and status N');
    const details = sql.rows(`SELECT billing_no, providerohip_no, service_code, service_count, amountclaim, amountpay,
      service_date, error_code, billtype FROM radetail WHERE raheader_no=${raNo} ORDER BY billing_no`);
    h.assert(details.length === 2, 'The import did not write one radetail per RA item');
    h.assert(sql.rows(`SELECT hin FROM radetail WHERE raheader_no=${raNo}`)
      .every(([hin]) => hin === `${field(owned.hin, 12)}ZZ`),
    'The remittance import truncated the health number or version');
    for (const claim of raClaims) {
      const row = details.find(r => r[0] === claim.id);
      h.assert(row && row.slice(1).join('|') === [owned.ohipNo, claim.code, '01', claim.fee, claim.paid, SERVICE_DATE,
        claim.error, 'HCP'].join('|'), 'A radetail row does not equal its RA item');
    }
    h.assert(fs.existsSync(path.join(documentDir, raName)), 'The RA file was not stored in DOCUMENT_DIR');
    const cells = (await raRow(frame, marker).first().locator('td').allInnerTexts()).map(cell => cell.trim());
    h.assert(cells[1] === PAYMENT_DATE && cells[3] === '2/2' && cells[4] === remittance.cheque,
      'The reconciliation row does not show the payment date, counts and total');
    h.assert(statuses() === 'B|B', 'Importing the RA changed the claim statuses');
  });

  let frame;
  await s.step('Billing Reconciliation ▸ Error lists only the rejected owned claim with its explanatory code', async () => {
    frame = await openAdminFrame(admin, '/billing/CA/ON/ViewGenRA', 'table');
    const row = raRow(frame, marker);
    h.assert(await row.count() === 1, 'Billing Reconciliation does not list the owned RA exactly once');
    h.assert(await row.locator('a, button', { hasText: /^Settle$/ }).count() === 1, 'A new RA does not offer Settle');
    const errors = await s.popup(frame.page(), row.locator('a', { hasText: 'Error' }), 'ra-error');
    await errors.locator('select[name="proNo"]').selectOption(owned.ohipNo);
    await ui.clickAndAwaitReload(errors, errors.locator('input[type="submit"][value="Generate"]'));
    const rows = errors.locator('table.myIvory tr').filter({ hasNot: errors.locator('th') });
    h.assert(await rows.count() === 1, 'The error report does not list exactly the rejected claim');
    const cells = (await rows.first().locator('td').allInnerTexts()).map(cell => cell.trim());
    h.assert(cells[0] === rejectedClaim.id && cells[3] === 'A001A' && cells[7] === 'AD',
      'The error row does not show the rejected claim, its code and the AD explanation');
    await errors.close();
  });

  await s.step('GET against the settle mutator is refused and settles nothing', async () => {
    const probe = await authenticatedProbe(s, h.appUrl(s.config.baseUrl, '/billing/CA/ON/ViewOnGenRAsettle'),
      { params: { rano: String(raNo) }, maxRedirects: 0 });
    h.assert(probe.status() === 405, 'ViewOnGenRAsettle must reject GET with 405');
    h.assert(statuses() === 'B|B' && sql.value(`SELECT status FROM raheader WHERE raheader_no=${raNo}`) === 'N',
      'The refused GET settled a claim or the RA');
  });

  await s.step('Upload MOH files imports the claims error report for the rejected claim and shows it', async () => {
    const { frame: page, status } = await uploadMohFile(s, admin, errorName, buildErrorReport({ owned, claim: raClaims[1] }),
      '/oscarBilling/DocumentErrorReportUpload');
    // The import commits before the report page renders; prove the rows first.
    const rows = sql.rows(`SELECT billing_no, providerohip_no, group_no, code, unit, fee, TRIM(code_error), TRIM(claim_error),
      status FROM billing_on_eareport WHERE report_name=${h.sqlString(errorName)} ORDER BY code`);
    h.assert(rows.length === 2 && rows[1][0] === rejectedClaim.id && rows[1][3] === 'A003A'
      && rows[1][6] === 'B01' && rows[1][7] === rows[0][7], 'The continuation item lost its claim or errors');
    const [billingNo, ohipNo, groupNo, code, unit, rowFee, codeError, claimError, rowStatus] = rows[0];
    h.assert(billingNo === rejectedClaim.id && ohipNo === owned.ohipNo && groupNo === owned.groupNo && code === 'A001A'
      && unit === '01' && Number(rowFee) === Number(fee.A001A) && codeError.startsWith('A3F') && claimError === 'VH9 E02 E03 E04 E05 R01 R02 R03 R04 R05'
      && rowStatus === 'N', 'The billing_on_eareport row does not equal the uploaded report');
    h.assert(fs.existsSync(path.join(documentDir, errorName)), 'The error report was not stored in DOCUMENT_DIR');
    h.assert(statuses() === 'B|B', 'Importing the error report changed the claim statuses');
    h.assert(status === 200, `The claims error report page answered HTTP ${status}`);
    const text = (await page.locator('body').innerText()).replace(/\s+/g, ' ');
    h.assert(text.includes('Claims Error Report') && text.includes(`Provider #: ${owned.ohipNo}`),
      'The error report page does not show the report and the owned provider');
    h.assert(text.includes(rejectedClaim.id.padStart(8, '0')) && text.includes('A001A'),
      'The error report page does not show the rejected invoice and its code');
    h.assert(text.includes(owned.hin) && text.includes('FAKEPW')
      && await page.getByText('A001A', { exact: true }).count() === 1,
    'The registration row replaced the claim identity or duplicated the transaction in the report');
    for (const item of ['A001A', 'A003A']) {
      const line = page.getByText(item, { exact: true }).locator('xpath=ancestor::tr[1]');
      const cells = await line.locator('td').allInnerTexts();
      h.assert(cells[0].includes(owned.hin) && cells[2].trim() === rejectedClaim.id.padStart(8, '0')
        && cells[7].includes('VH9'), 'A displayed item is missing its claim identity or claim errors');
    }
    for (const explanation of ERROR_EXPLANATIONS) {
      h.assert(text.includes(explanation), 'The report page omitted an explanation record');
    }
    const persistedDetails = () => sql.rows(`SELECT process_date, dob, RTRIM(exp), hin, ver
      FROM billing_on_eareport WHERE report_name=${h.sqlString(errorName)} ORDER BY code`);
    const expected = ['2004-05-20', '1980-01-02', ERROR_EXPLANATIONS.map(message => `A3|${message}`).join('; '), owned.hin, 'ZZ'];
    h.assert(JSON.stringify(persistedDetails()) === JSON.stringify([expected, ['2004-05-20', '1980-01-02', '', owned.hin, 'ZZ']]),
      'The imported error report lost its dates, following explanation or health-number fields');
    const replay = await uploadMohFile(s, admin, errorName, buildErrorReport({ owned, claim: raClaims[1] }),
      '/oscarBilling/DocumentErrorReportUpload');
    h.assert(replay.status === 200, `Reimporting the same claims error report answered HTTP ${replay.status}`);
    h.assert(JSON.stringify(persistedDetails()) === JSON.stringify([expected, ['2004-05-20', '1980-01-02', '', owned.hin, 'ZZ']]),
      'Reimporting the report duplicated or altered the claim error row');
    h.assert(statuses() === 'B|B', 'Reimporting the error report changed claim statuses');
  });

  await s.step('Billing Reconciliation ▸ Report shows the cheque, balance forward, transaction and message', async () => {
    frame = await openAdminFrame(admin, '/billing/CA/ON/ViewGenRA', 'table');
    const row = raRow(frame, marker);
    const report = await s.popup(frame.page(), row.locator('a, button', { hasText: /^Report$/ }), 'ra-description');
    await report.locator('body').waitFor();
    const text = (await report.locator('body').innerText()).replace(/\s+/g, ' ');
    h.assert(text.includes(`Cheque amount: ${remittance.cheque}`), 'The RA description does not show the cheque amount');
    h.assert(text.includes('Balance Forward Record') && text.includes('Claims Adjustment Advances Reductions Deductions'),
      'The RA description does not show the balance forward section');
    h.assert(text.includes('Accounting Transaction Record') && text.includes(`${marker} advance`) && text.includes('10.00'),
      'The RA description does not show the accounting transaction');
    h.assert(text.includes(`${marker} remittance message`), 'The RA description does not show the HR8 message');
    h.assert(sql.value(`SELECT CONCAT_WS('|', totalamount, records, claims, status) FROM raheader WHERE raheader_no=${raNo}`)
      === `${remittance.cheque}|2|2|N`, 'Viewing the description changed the RA totals or status');
    h.assert(sql.value(`SELECT COUNT(*) FROM billing_on_premium WHERE raheader_no=${raNo}`) === '0',
      'A remittance without premium messages recorded premium payments');
    await report.close();
  });

  await s.step('Summary lists both owned claims with invoiced and paid amounts and stores the totals', async () => {
    const row = raRow(frame, marker);
    const summary = await s.popup(frame.page(), row.locator('a, button', { hasText: /^Summary$/ }), 'ra-summary');
    await summary.locator('select[name="proNo"]').waitFor();
    await summary.locator('select[name="proNo"]').selectOption(owned.ohipNo);
    await ui.clickAndAwaitReload(summary, summary.locator('input[type="submit"][value="Generate"]'));
    await summary.locator('#ra_table').waitFor();
    for (const claim of raClaims) {
      const cells = (await summary.locator('#ra_table tbody tr').filter({ hasText: claim.code }).first()
        .locator('td').allInnerTexts()).map(cell => cell.trim());
      // The existing summary renders a blank MOH error code as its "**" marker.
      const displayedError = claim.error || '**';
      h.assert(cells[0] === claim.id && cells[6] === claim.code && Number(cells[7]) === Number(claim.fee)
        && Number(cells[8]) === Number(claim.paid) && cells[12] === displayedError,
      `Summary fields differ for owned claim ${claim.id}: expected ${JSON.stringify([claim.id, claim.code, claim.fee, claim.paid, displayedError])}; observed ${JSON.stringify([cells[0], cells[6], cells[7], cells[8], cells[12]])}`);
      h.assert(cells[2] === `${marker},Workflow` && cells[4] === owned.hin,
        'The stored remittance version prevented the summary from matching the owned patient');
    }
    h.assert((await summary.locator('#amountPay').innerText()).trim() === remittance.cheque, 'The summary paid total is wrong');
    h.assert(sql.value(`SELECT content FROM raheader WHERE raheader_no=${raNo}`).includes(`<xml_total>${remittance.cheque}</xml_total>`),
      'The summary did not store the paid total on the raheader');
    await summary.close();
  });

  await s.step('Settle reconciles the RA: the paid claim settles, the rejected claim stays billed', async () => {
    frame = await openAdminFrame(admin, '/billing/CA/ON/ViewGenRA', 'table');
    await frame.waitForLoadState('load');
    const row = raRow(frame, marker);
    let response;
    const dialogs = await h.withExpectedDialogs(frame.page(), async () => {
      [response] = await settleOperations([
        admin.waitForResponse(r => r.request().method() === 'POST'
          && new URL(r.url()).pathname.endsWith('/billing/CA/ON/ViewOnGenRAsettle'), { timeout: 30000 }),
        // The response page replaces itself with the RA list. Wait for that
        // new document before inspecting it; opening another iframe here can
        // abort the list's script and stylesheet requests mid-load.
        admin.waitForEvent('framenavigated', {timeout: 30000, predicate: f => f === frame
          && new URL(f.url()).pathname.endsWith('/billing/CA/ON/ViewGenRA')})
          .then(f => f.waitForLoadState('load')),
        row.locator('a, button', { hasText: /^Settle$/ }).click(),
      ]);
    });
    h.assert(dialogs.length === 1 && dialogs[0].type === 'confirm' && dialogs[0].text === RECONCILE_CONFIRM,
      'Settle must ask the reconcile confirmation exactly once');
    h.assert(response.status() === 200, `Settle answered HTTP ${response.status()}`);
    settlementRequest={url:response.url(),method:response.request().method(),body:response.request().postData()};
    h.assert(statuses() === 'S|B', 'Settle did not settle exactly the paid claim');
    h.assert(sql.value(`SELECT status FROM raheader WHERE raheader_no=${raNo}`) === 'S', 'Settle did not mark the RA settled');
    const settled = raRow(frame, marker);
    await settled.locator('a, button', { hasText: /^S35$/ }).waitFor({ state: 'visible', timeout: 30000 });
    h.assert(await settled.locator('a, button', { hasText: /^Settle$/ }).count() === 0
      && await settled.locator('a, button', { hasText: /^S35$/ }).count() === 1, 'The settled RA still offers Settle');
  });

  if(afterSettlement)await afterSettlement({owned,paidClaim,rejectedClaim,raClaims,remittance,raName,errorName,documentDir,edtInbox,statuses,admin,frame,raNo,settlementRequest,extensionState});

  await s.step('unused ImportOnRA is absent for authenticated GET, HEAD and CSRF-valid POST', async () => {
    h.assert(legacyRequests.length === 0, 'The supported RA workflow still calls the retired import route');
    const token = await ui.csrfTokenPresent(s.schedule);
    const before = sql.value('SELECT CONCAT((SELECT COUNT(*) FROM raheader),"|",(SELECT COUNT(*) FROM radetail))');
    for (const method of ['GET', 'HEAD', 'POST']) {
      const response = await s.context.request.fetch(h.appUrl(s.config.baseUrl, legacyPath), {
        method, maxRedirects: 0,
        ...(method === 'POST' ? { form: { 'CSRF-TOKEN': token }, headers: { 'CSRF-TOKEN': token } } : {}),
      });
      const status = response.status();
      await response.dispose();
      h.assert(status === 404, `Retired ImportOnRA must return 404 for ${method}, received ${status}`);
    }
    h.assert(sql.value('SELECT CONCAT((SELECT COUNT(*) FROM raheader),"|",(SELECT COUNT(*) FROM radetail))') === before,
      'Requests to the retired route changed RA records');
  });
}

if (require.main === module) runWorkflow('billing-on-ra-import', workflow, { openPatient: true, openMaster: false });
module.exports = { workflow, buildRemittance, buildErrorReport, uploadMohFile, raRow, assertOwnedRemittance };
