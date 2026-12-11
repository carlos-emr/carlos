#!/usr/bin/env node
/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 * @since 2026-12-10
 */

/*
 * The Ontario billing fixes carried from #7166 into #7141, one browser step per fix. The steps
 * are named 7141-<item> after the issue's item list.
 * User paths and assertions:
 *   7141-A4  Master Record ▸ Hospital Billing ▸ SLI code HOP ▸ Next: the Confirmation's SLI Code
 *            row shows HOP; the N/A choice (the clinic number) shows "Not Applicable".
 *   7141-A5  Billing ▸ Generate OHIP diskette (ViewBillingONMRI) for one provider whose only claim
 *            fails validation (patient date of birth blank): the page reports the rejected claim
 *            file, and no disk-name, filename or batch-header row is left holding the batch number.
 *   7141-A11 Administration ▸ Billing ▸ INR Batch Billing ▸ patient ▸ update with the billing INR
 *            number blanked: the popup stays open and shows "Missing billing INR number.".
 *   7141-A12 Administration ▸ Billing ▸ Batch Billing ▸ tick two rows, one patient record then
 *            deleted ▸ Generate: the billing.batchbilling.rowsNotFound text, that row marked
 *            "Patient record not found" and unticked, the other still ticked, nothing billed.
 *   7141-A13 Batch Billing open in two windows ▸ the first removes a row ▸ the second, still
 *            showing it, removes it with another row: the billing.batchbilling.rowNotInBatch text,
 *            the other row kept in the batch and ticked.
 *   7141-B3  Administration ▸ Billing ▸ Upload MOH files ▸ an RA file with two HR1 groups on one
 *            payment date: one radetail row per RA item.
 *   7141-C7  The legacy Administration page (admin/ViewAdmin) ▸ Payments Received: the popup
 *            opens under the context path and loads the Payments Received page.
 *   7141-C9  The billing status report (ViewBillingONStatus) as a saved link with a visit
 *            location and no service-code or billing-form filter: the owned claim is listed and
 *            no data-load or claim-file error page is shown.
 *   7141-C11 Billing History ▸ Edit ▸ Payments List of a third-party bill whose one payment's
 *            amount cannot be confirmed: the note does not call the payment "imported".
 *   7141-D5  Administration ▸ Billing ▸ GST control ▸ save a blank percent, then "abc":
 *            #gstControlErrors says why nothing was saved, and gstControl is unchanged.
 * Before the fixes: A4's SLI row was blank, A5 left the empty disk rows, A11's popup closed as if
 * saved, A12 showed a not-confirmed banner with no row named (an unexpected rollback), A13 showed a
 * blank page, B3 dropped every group after the first, C7 opened /billing/... outside the context
 * path, C9 failed its query (UnknownPathException) and showed a claim-file failure, C11 said
 * "imported", D5 dropped the value without a message. A17 has no browser step.
 * Every step runs even when an earlier one fails; each failure is printed as it happens, and the
 * check fails at the end naming every failed step (the first is the reported failedStep).
 * Fixtures: runWorkflow FAKE- patient; two FAKE- billing providers (createBillingFixture) for A5
 * and B3, each with its own claims; a FAKE- billing INR row; per batch step a FAKE- provider, two
 * FAKE- patients and their batch rows; owned bills (seedOwnedBill) for C9 and C11 with a payment
 * row (and, for C11, its linked billing_on_ext amount); the synthetic RA file and its raheader/
 * radetail rows and stored copies; any disk rows the rejected claim file left; the gstControl
 * rows, snapshotted and restored. Nothing is sent to MOH/MCEDT.
 */

const fs = require('node:fs');
const path = require('node:path');
const { randomInt } = require('node:crypto');
const h = require('./lib/playwright-harness');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { retireOwnedFile } = require('./lib/owned-file-retirement');
const {
  checkedDiskDirectory, generateProviderDisk, closeObservedDiskPage, isoDate,
} = require('./billing-on-group-disk-zero-total-playwright-checks');
const { buildRemittance, uploadMohFile, raRow, assertOwnedRemittance } = require('./billing-on-ra-import-playwright-checks');
const { createBillingFixture, openAdministration, openAdminFrame } = require('./billing-on-ohip-simulation-report-playwright-checks');
const { seedOwnedBill, openHistory, openCorrection } = require('./billing-on-invoice-third-party-playwright-checks');
const { adminFrame, navigates } = require('./billing-on-admin-config-playwright-checks');

const { pickServiceDate, fillBill } = require('./billing-on-hospital-shortcut-playwright-checks');

const { drainWrites, hasUncertainWrites } = require('./lib/uncertain-server-writes');

const NAME = 'billing-on-issue-7141';
const STEP_COUNT = 10;
const CODE = 'A007A';
const DX = '250';
const SAVE_ROUTE = /\/billing\/CA\/ON\/BillingShortcutPg2Save/;
const DEFAULT_DISK_DIR = '/var/lib/carlos-emr/CarlosDocument/carlos/billing/download';
const DEFAULT_DOCUMENT_DIR = '/var/lib/carlos-emr/CarlosDocument/carlos/document';
const DEFAULT_EDT_INBOX = '/var/lib/carlos-emr/CarlosDocument/carlos/onEDTDocs/inbox';
// The payment date buildRemittance writes into every HR1 record.
const RA_PAYMENT_DATE = '20040615';
const RA_CLAIM_DATE = '2004-05-12';

// Message text, from src/main/resources/oscarResources_en.properties and the fixed actions.
const ROWS_NOT_FOUND = '{0} of the {1} selected rows name a patient record that could not be found. They are marked below'
  + ' and have been unticked. Nothing in this batch was billed.';
const ROW_NOT_FOUND = 'Patient record not found';
const ROW_NOT_IN_BATCH = 'A selected row is no longer in the batch list, so nothing was removed. Your other selections are'
  + ' kept: choose Remove again.';
const REMOVE_CONFIRM = 'Do you wish to remove your selected demographics from batch billing?';
const INR_MISSING = 'Missing billing INR number.';
const GST_NOT_SAVED = 'Enter the GST percent as a whole number, for example 5 or 13. Nothing was saved.';
const UNCONFIRMED_NOTE = 'Some payments show no amount, because their amounts cannot be confirmed from the stored records.';

const owned = id => /^[1-9]\d*$/.test(String(id));
const flat = text => String(text).replace(/ /g, ' ').replace(/\s+/g, ' ').trim();
const format = (pattern, ...values) => values.reduce((text, value, i) => text.replace(`{${i}}`, value), pattern);

function isoDay(date) {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
}

function directory(env, fallback) {
  const dir = process.env[env] || fallback;
  check(path.isAbsolute(dir) && fs.statSync(dir).isDirectory(), `${env} must name an existing directory`);
  return fs.realpathSync(dir);
}

// Only fixed messages from these assertions are safe for logs. Browser exceptions can contain page text.
class CheckFailure extends Error {}
function check(condition, message) {
  if (!condition) throw new CheckFailure(message);
}

async function assertDiskSettled(context) {
  await drainWrites(context);
  check(!hasUncertainWrites(context), 'Disk POST outcome is unknown; retain fixtures for reconciliation');
}

// The session checks the live recorder after every step. Keep evidence from failed steps separate until
// the last step, when it can be returned to the shared failure reporter without failing an unrelated step.
function stepRunner(s, log = console.log) {
  const failures = [];
  const archived = h.createRecorder();
  return {
    async run(label, body) {
      const marks = Object.fromEntries(Object.entries(archived).map(([key]) => [key, s.recorder[key].length]));
      try {
        await s.step(label, async () => {
          const before = new Set(s.context.pages());
          try {
            await body();
          } finally {
            // Drain pages opened by this step before checking or archiving its browser signals.
            for (const page of s.context.pages()) {
              if (!before.has(page) && !page.isClosed()) await page.close();
            }
          }
        });
      } catch (error) {
        if (hasUncertainWrites(s.context)) {
          throw h.markFailedStep(new CheckFailure('Disk POST outcome is unknown; workflow stopped and fixtures retained'), label);
        }
        if (error && typeof error.exitCode === 'number' && /^Interrupted by SIG/.test(error.message || '')) throw error;
        for (const key of Object.keys(archived)) {
          for (const entry of s.recorder[key].splice(marks[key])) {
            const evidence = { label: label.split(' ')[0] };
            if (Number.isInteger(entry.status)) evidence.status = entry.status;
            if (['log', 'error', 'warning', 'confirm', 'alert', 'prompt'].includes(entry.type)) evidence.type = entry.type;
            archived[key].push(evidence);
          }
        }
        const message = error instanceof CheckFailure ? error.message
          : error && error.name === 'TimeoutError' ? 'Browser operation timed out'
          : 'Browser, fixture or strict-recorder assertion failed';
        failures.push(label);
        log(`  FAIL ${NAME}: ${label} -- ${message}`);
      }
    },
    finish() {
      if (!failures.length) return;
      for (const [key, entries] of Object.entries(archived)) s.recorder[key].push(...entries);
      const ids = failures.map(label => label.split(' ')[0]);
      throw h.markFailedStep(new Error(`${failures.length} of ${STEP_COUNT} steps failed: ${ids.join(', ')}`), failures[0]);
    },
  };
}

function scheduleFee(sql, code) {
  const fee = sql.value(`SELECT value FROM billingservice WHERE service_code=? AND region='ON'
    AND billingservice_date<=CURDATE() ORDER BY billingservice_date DESC LIMIT 1`, [code]);
  check(/^\d+(\.\d+)?$/.test(fee) && Number(fee) > 0, `${code} has no positive Ontario fee`);
  return Number(fee).toFixed(2);
}

/** Run `action` and wait for `page`'s next document (the URL alone cannot tell a re-post apart). */
async function navigation(page, action, waitFor) {
  const loaded = page.waitForEvent('framenavigated', { predicate: frame => frame === page.mainFrame(), timeout: 30000 });
  loaded.catch(() => {});
  await action();
  await loaded;
  await page.waitForLoadState('domcontentloaded');
  if (waitFor) await page.waitForURL(waitFor, { waitUntil: 'domcontentloaded' });
}

/** Run `action` and wait for `frame` (inside `page`) to finish its next navigation. */
async function frameNavigation(page, frame, action) {
  const navigated = page.waitForEvent('framenavigated', { predicate: f => f === frame, timeout: 30000 });
  navigated.catch(() => {});
  await action();
  await navigated;
  await frame.waitForLoadState('domcontentloaded');
}

/* ---------- A4: hospital (shortcut) billing confirmation ---------- */

async function nextToConfirmation(page) {
  await navigation(page, () => page.locator('form[name="titlesearch"] [type="submit"][name="submit"]').click(), SAVE_ROUTE);
  await h.assertNotErrorPage(page, 'shortcut confirmation');
  check(/Confirmation/.test(await page.locator('body').innerText()), 'Next did not show the Confirmation page');
}

/** The Confirmation's "SLI Code" value cell, read from its own two-cell row. */
async function sliShown(page) {
  const cells = await page.locator('tr').evaluateAll(rows => rows
    .filter(row => row.cells.length === 2 && row.cells[0].textContent.trim() === 'SLI Code')
    .map(row => row.cells[1].textContent));
  check(cells.length === 1, 'The Confirmation page has no SLI Code row');
  return flat(cells[0]);
}

async function stepA4(s) {
  const { sql, patient, provider, master } = s;
  const claims = () => sql.value(`SELECT COUNT(*) FROM billing_on_cheader1 WHERE demographic_no=?`, [patient]);
  const before = claims();
  const admission = isoDay(new Date(Date.now() - 2 * 24 * 3600 * 1000));
  const page = await s.popup(master, master.locator('#hospitalBillingLink'), 'issue-7141-shortcut');
  try {
    await page.locator('form[name="titlesearch"]').waitFor();
    await pickServiceDate(page);
    await fillBill(page, { admission, provider });
    const sli = page.locator('select[name="xml_slicode"]');
    check(await sli.locator('option[value="HOP "]').count() === 1, 'Page 1 offers no HOP SLI code');
    await sli.selectOption({ value: 'HOP ' });
    await nextToConfirmation(page);
    const shown = await sliShown(page);
    check(shown === 'HOP', `The Confirmation's SLI Code row shows ${shown ? 'a different code' : 'nothing (blank)'},`
      + ' not the chosen SLI code HOP');

    // Back to Edit, choose N/A (the clinic number), Next: only now is it "Not Applicable".
    const dialogs = await h.withExpectedDialogs(page, async () => {
      await navigation(page, () => page.locator('input[type="submit"][name="button"][value="Back to Edit"]').click(), SAVE_ROUTE);
    });
    check(dialogs.length === 1 && dialogs[0].type === 'confirm', 'Back to Edit did not ask once before returning');
    await page.locator('form[name="titlesearch"]').waitFor();
    await page.locator('input[name="xml_vdate"]').fill(admission);
    await page.keyboard.press('Escape');
    await page.locator('select[name="xml_slicode"]').selectOption({ index: 0 });
    await nextToConfirmation(page);
    const notApplicable = await sliShown(page);
    check(notApplicable === 'Not Applicable',
      'The N/A SLI choice does not show "Not Applicable" on the Confirmation');
    check(claims() === before, 'Next wrote a claim before Save');
  } finally {
    if (!page.isClosed()) await page.close();
  }
}

/* ---------- A5: a rejected new claim file releases its batch number ---------- */

function rejectionRows(sql, fixture) {
  const { providerNo, ohipNo, groupNo } = fixture;
  return {
    disks: sql.rows('SELECT id FROM billing_on_diskname WHERE groupno=?', [groupNo]),
    filenames: sql.rows('SELECT id FROM billing_on_filename WHERE providerno=? AND providerohipno=?', [providerNo, ohipNo]),
    headers: sql.rows('SELECT id FROM billing_on_header WHERE group_num=? AND provider_reg_num=?', [groupNo, ohipNo]),
  };
}

// Cover all month letters so a database/application timezone difference cannot select a different expected sequence.
function firstBatchNames({ groupNo, ohipNo }) {
  return [...'ABCDEFGHIJKL'].flatMap(month => [`H${month}${groupNo}.001`, `H${month}${groupNo}_${ohipNo}_001.html`]);
}

function filenameReservations(sql, names) {
  const columns = [['billing_on_diskname', 'ohipfilename'], ['billing_on_filename', 'htmlfilename'],
    ['billactivity', 'ohipfilename'], ['billactivity', 'htmlfilename'],
    ['billing_filename_import', 'original_filename'], ['billing_filename_import', 'imported_filename']];
  const placeholders = names.map(() => '?').join(',');
  const counts = columns.map(([table, column]) => `(SELECT COUNT(*) FROM ${table} WHERE ${column} IN (${placeholders}))`);
  return sql.value(`SELECT ${counts.join(' + ')}`, columns.flatMap(() => names));
}

function assertReleased({ disks, filenames, headers }) {
  check(disks.length + filenames.length + headers.length === 0,
    `The rejected claim file kept ${disks.length} disk-name, ${filenames.length} filename and ${headers.length} batch-header rows`);
}

function diskOutputs(dir, { groupNo, ohipNo }) {
  check(/^\d{4}$/.test(groupNo) && /^\d{6}$/.test(ohipNo), 'Invalid owned billing group or OHIP number');
  const name = `H[A-L]${groupNo}(?:\\.\\d{3}|_${ohipNo}_\\d{3}\\.html)`;
  // BillingOutputFiles.temporarySibling uses the target basename and Files.createTempFile's suffix.
  const pattern = new RegExp(`^(?:${name}(?:\\.\\d+)?|\\.ohip-preview-${name}-[^/]+\\.bak`
    + `|\\.ohip-(?:write|rollback)-${name}-[^/]+\\.tmp)$`);
  return fs.readdirSync(dir).filter(entry => pattern.test(entry));
}

function retireDiskOutputs(diskDir, fixture, marker) {
  for (const file of diskOutputs(diskDir, fixture)) {
    // A matching filename alone does not prove ownership of file contents.
    retireOwnedFile(path.join(diskDir, file), bytes => bytes.includes(fixture.groupNo + fixture.ohipNo)
      || bytes.includes(marker) || bytes.includes('OHIP No.' + fixture.ohipNo));
  }
  check(diskOutputs(diskDir, fixture).length === 0, 'Owned claim-file artifacts remain');
}

async function stepA5(s) {
  const { sql, patient, marker } = s;
  const diskDir = checkedDiskDirectory(process.env.OHIP_DISK_DIR || DEFAULT_DISK_DIR);
  const serviceDate = isoDate('GROUP_DISK_SERVICE_DATE', process.env.GROUP_DISK_SERVICE_DATE, '2003-02-03');
  const fee = scheduleFee(sql, CODE);
  const fixture = createBillingFixture(s);
  const firstNames = firstBatchNames(fixture);
  check(filenameReservations(sql, firstNames) === '0', 'The first batch filename was already reserved before setup');
  // Never adopt orphan rows or files left by a previous run. This suite runs exclusively.
  assertReleased(rejectionRows(sql, fixture));
  check(diskOutputs(diskDir, fixture).length === 0, 'The fixture disk filenames already exist');
  s.cleanup(() => {
    const rows = rejectionRows(sql, fixture);
    const statements = [];
    // Import history alone is never ours. Only withdraw a mapping for a proved run-owned source row
    // and a previously unreserved filename. Leave any other unexpected reservation intact and report it.
    const marks = firstNames.map(() => '?').join(',');
    const activities = sql.rows(`SELECT id FROM billactivity WHERE groupno=? AND providerohipno=?
      AND (ohipfilename IN (${marks}) OR htmlfilename IN (${marks}))`,
    [fixture.groupNo, fixture.ohipNo, ...firstNames, ...firstNames]);
    for (const [table, sources] of [['billing_on_diskname', rows.disks], ['billing_on_filename', rows.filenames],
      ['billactivity', activities]]) {
      for (const [id] of sources) {
        statements.push({ query: `DELETE FROM billing_filename_import WHERE source_table=? AND source_id=?
          AND (original_filename IN (${marks}) OR imported_filename IN (${marks}))`, parameters: [table, id, ...firstNames, ...firstNames] });
      }
    }
    for (const [id] of activities) {
      statements.push({ query: 'DELETE FROM billactivity WHERE id=? AND groupno=? AND providerohipno=?',
        parameters: [id, fixture.groupNo, fixture.ohipNo] });
    }
    for (const [id] of rows.headers) {
      statements.push({ query: "DELETE FROM billing_on_repo WHERE category='billing_on_header' AND h_id=?", parameters: [id] },
        { query: 'DELETE FROM billing_on_header WHERE id=? AND group_num=? AND provider_reg_num=?',
          parameters: [id, fixture.groupNo, fixture.ohipNo] });
    }
    for (const [id] of rows.filenames) {
      statements.push({ query: 'DELETE FROM billing_on_filename WHERE id=? AND providerno=? AND providerohipno=?',
        parameters: [id, fixture.providerNo, fixture.ohipNo] });
    }
    for (const [id] of rows.disks) {
      check(sql.value('SELECT COUNT(*) FROM billing_on_filename WHERE disk_id=? AND NOT (providerno <=> ? AND providerohipno <=> ?)',
        [id, fixture.providerNo, fixture.ohipNo]) === '0', 'The fixture disk contains a different provider');
      check(sql.value('SELECT COUNT(*) FROM billing_on_header WHERE disk_id=? AND NOT (group_num <=> ? AND provider_reg_num <=> ?)',
        [id, fixture.groupNo, fixture.ohipNo]) === '0', 'The fixture disk contains an unrelated batch header');
      statements.push({ query: 'DELETE FROM billing_on_diskname WHERE id=? AND groupno=?', parameters: [id, fixture.groupNo] });
    }
    if (statements.length) sql.transaction(statements);
    assertReleased(rejectionRows(sql, fixture));
    retireDiskOutputs(diskDir, fixture, marker);
    check(filenameReservations(sql, firstNames) === '0', 'The fixture left the first batch filename reserved');
  });
  const claim = fixture.addClaim({ tag: 'A5', date: serviceDate, status: 'O', items: [{ code: CODE, fee }] });
  const [birth] = sql.rows(`SELECT year_of_birth, month_of_birth, date_of_birth FROM demographic WHERE demographic_no=?`, [patient]);
  // A blank date of birth is a fatal claim-file error (Header1: Date of birth missing or invalid).
  let page;
  try {
    sql.execute(`UPDATE demographic SET year_of_birth='', month_of_birth='', date_of_birth=''
      WHERE demographic_no=? AND last_name=?`, [patient, marker]);
    page = await generateProviderDisk(s.context, s.config, s.recorder, { start: serviceDate, end: serviceDate },
      fixture.providerNo, false, true);
    const banner = page.locator('#ohip-generation-validation');
    check(await banner.count() === 1 && (await banner.innerText()).includes('Date of birth missing or invalid'),
      'The diskette page did not report the rejected claim file (precondition)');
    assertReleased(rejectionRows(sql, fixture));
    check(filenameReservations(sql, firstNames) === '0', 'The rejected claim left its batch filename reserved');
    check(diskOutputs(diskDir, fixture).length === 0, 'A rejected claim file left an output on disk');
    check(sql.value("SELECT CONCAT_WS('|', status, header_id) FROM billing_on_cheader1 WHERE id=?", [claim.id]) === 'O|0',
      'The rejected claim is no longer an unbilled claim');
  } finally {
    await closeObservedDiskPage(page, s.context);
    await assertDiskSettled(s.context);
    sql.execute('UPDATE demographic SET year_of_birth=?, month_of_birth=?, date_of_birth=? WHERE demographic_no=? AND last_name=?',
      [...birth, patient, marker]);
  }
  // Use the normal disk generator again with the repaired claim. A vanished row alone
  // cannot prove that another filename owner did not consume the allocator's first sequence.
  let retry;
  try {
    retry = await generateProviderDisk(s.context, s.config, s.recorder, { start: serviceDate, end: serviceDate },
      fixture.providerNo, false, true);
    const disks = sql.rows(`SELECT d.ohipfilename,f.htmlfilename,d.batchcount
      FROM billing_on_diskname d JOIN billing_on_filename f ON f.disk_id=d.id
      JOIN billing_on_header hdr ON hdr.disk_id=d.id JOIN billing_on_cheader1 claim ON claim.header_id=hdr.id
      WHERE d.groupno=? AND f.providerno=? AND f.providerohipno=? AND claim.id=? AND claim.status='B'`,
    [fixture.groupNo, fixture.providerNo, fixture.ohipNo, claim.id]);
    check(disks.length === 1, 'The repaired claim did not generate a batch');
    const [ohip, html, sequence] = disks[0];
    check(sequence === '1' && firstNames.includes(ohip) && ohip.endsWith('.001')
      && html === `${ohip.slice(0, -4)}_${fixture.ohipNo}_001.html`, 'The repaired claim did not reuse the first batch number');
    check(fs.existsSync(path.join(diskDir, ohip)) && fs.existsSync(path.join(diskDir, html)),
      'The repaired claim did not publish the claim file and its companion');
  } finally {
    await closeObservedDiskPage(retry, s.context);
    await assertDiskSettled(s.context);
    // Restore while this step still owns the header. Later invoice fixtures retire all owned claims
    // for the same workflow patient during the session's reverse-order cleanup.
    sql.execute("UPDATE billing_on_cheader1 SET status='O',header_id=0 WHERE id=? AND demographic_no=? AND provider_no=? AND comment1=?",
      [claim.id, patient, fixture.providerNo, `${marker} A5`]);
    check(sql.value("SELECT CONCAT_WS('|',status,header_id) FROM billing_on_cheader1 WHERE id=?", [claim.id]) === 'O|0',
      'The positive-control claim could not be restored before fixture removal');
  }
}

/* ---------- A11: INR update with a blank billing INR number ---------- */

async function stepA11(s, administration) {
  const { sql, patient, provider, marker } = s;
  const ohip = sql.value('SELECT ohip_no FROM provider WHERE provider_no=?', [provider]);
  const name = `${marker},Workflow`;
  s.cleanup(() => {
    sql.execute('DELETE FROM billinginr WHERE demographic_no=? AND demographic_name=?', [patient, name]);
    check(sql.value('SELECT COUNT(*) FROM billinginr WHERE demographic_no=? AND demographic_name=?', [patient, name]) === '0',
      'The owned INR billing row was not removed');
  });
  const inrNo = h.insertId(sql, `INSERT INTO billinginr (demographic_no,demographic_name,hin,dob,provider_no,provider_ohip_no,
      provider_rma_no,creator,diagnostic_code,service_code,service_desc,billing_amount,billing_unit,createdatetime,status)
    VALUES (?,?,'','19800102',?,?,'',?,'286','G271A','INR management','13.05','1',NOW(),'N')`, 'INR billing',
    [patient, name, provider, ohip || '', provider]);
  const stored = () => sql.value("SELECT CONCAT_WS('|', status, diagnostic_code, service_code) FROM billinginr WHERE billinginr_no=?",
    [inrNo]);

  const admin = await administration();
  const inr = await openAdminFrame(admin, '/billing/CA/ON/ViewInrReportINR?provider_no=all', 'select[name="provider"]');
  const row = inr.locator('tr').filter({ has: inr.locator(`input[name="inrbilling${inrNo}"]`) });
  check(await row.count() === 1, 'The INR report does not list the owned INR row');
  const [popup] = await Promise.all([
    s.context.waitForEvent('page', { timeout: 20000 }),
    row.locator('a').first().click(),
  ]);
  try {
    // The form sits between table rows, so it has no box of its own: wait for it to exist.
    await popup.locator('form[name="serviceform"]').waitFor({ state: 'attached', timeout: 20000 });
    check(await popup.locator('input[name="billinginr_no"]').inputValue() === inrNo,
      'The INR update form did not open the owned row');
    // A record without its number: the form posts the billing INR number blank.
    await popup.locator('input[name="billinginr_no"]').evaluate(input => { input.value = ''; });
    const closed = popup.waitForEvent('close', { timeout: 20000 }).then(() => 'closed', () => 'open');
    const shown = popup.getByText(INR_MISSING, { exact: true }).waitFor({ timeout: 20000 }).then(() => 'shown', () => 'absent');
    const posted = s.context.waitForEvent('response', { timeout: 20000, predicate: r => r.request().method() === 'POST'
      && new URL(r.url()).pathname.endsWith('/billing/CA/ON/inr/DbUpdateINRbilling') });
    await popup.locator('input[name="inraction"][value="update"]').click({ noWaitAfter: true });
    const response = await posted;
    check(response.status() === 200, `The INR update answered HTTP ${response.status()}`);
    await Promise.race([closed, shown]);
    await new Promise(resolve => setTimeout(resolve, 300));
    check(!popup.isClosed(), `The INR update popup closed as if the update had been saved; it never showed "${INR_MISSING}"`);
    check(await shown === 'shown', `The INR update popup stayed open but does not show "${INR_MISSING}"`);
    check(stored() === 'N|286|G271A', 'The refused INR update changed the INR row');
  } finally {
    if (!popup.isClosed()) await popup.close();
  }
}

/* ---------- A12 / A13: batch billing ---------- */

function unusedProviderNo(sql) {
  for (let attempt = 0; attempt < 20; attempt++) {
    const candidate = String(randomInt(800000, 900000));
    if (sql.value(`SELECT (SELECT COUNT(*) FROM provider WHERE provider_no=?)
      + (SELECT COUNT(*) FROM providersite WHERE provider_no=?)
      + (SELECT COUNT(*) FROM billing_on_cheader1 WHERE provider_no=?)
      + (SELECT COUNT(*) FROM batch_billing WHERE billing_provider_no=?)`, Array(4).fill(candidate)) === '0') return candidate;
  }
  throw new CheckFailure('No unused provider number was found');
}

function cleanupBatch(sql, { providerNo, marker, tag, demos }) {
  const names = ['a', 'b'].map(suffix => `${marker}-${tag}${suffix}`);
  // A committed INSERT can lose its reply. Recover by the same run-unique marker, never by a sentinel ID.
  const patients = new Map(demos.map((demo, i) => [String(demo), names[i]]));
  for (const [demo, name] of sql.rows('SELECT demographic_no,last_name FROM demographic WHERE last_name IN (?,?)', names)) {
    patients.set(demo, name);
  }
  const ownsProvider = sql.value('SELECT COUNT(*) FROM provider WHERE provider_no=? AND last_name=? AND first_name=?',
    [providerNo, marker, `Batch ${tag}`]) === '1';
  const statements = [];
  const remove = (query, ...parameters) => statements.push({ query, parameters });
  const headers = [];
  for (const [demo, name] of patients) {
    check(owned(demo), 'Invalid batch patient ID');
    const patient = sql.rows('SELECT last_name FROM demographic WHERE demographic_no=?', [demo]);
    check(!patient.length || patient[0][0] === name, 'Batch patient ownership changed');
    check(ownsProvider, 'Batch provider ownership changed');
    for (const [header] of sql.rows('SELECT id FROM billing_on_cheader1 WHERE demographic_no=? AND provider_no=?',
      [demo, providerNo])) {
      headers.push(header);
      for (const [table, column] of [['billing_on_transaction', 'ch1_id'], ['billing_on_ext', 'billing_no'],
        ['billing_on_item', 'ch1_id']]) {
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
      + (SELECT COUNT(*) FROM billing_on_ext WHERE billing_no=?) + (SELECT COUNT(*) FROM billing_on_item WHERE ch1_id=?)`,
    [header, header, header]) === '0', 'Batch claim children remain');
  }
  for (const [demo, name] of patients) {
    check(sql.value(`SELECT (SELECT COUNT(*) FROM demographic WHERE demographic_no=? AND last_name=?)
      + (SELECT COUNT(*) FROM demographicArchive WHERE demographic_no=? AND last_name=?)
      + (SELECT COUNT(*) FROM batch_billing WHERE demographic_no=? AND billing_provider_no=?)
      + (SELECT COUNT(*) FROM billing_on_cheader1 WHERE demographic_no=? AND provider_no=?)`,
    [demo, name, demo, name, demo, providerNo, demo, providerNo]) === '0', 'Batch fixture rows remain');
  }
  if (ownsProvider) {
    check(sql.value(`SELECT (SELECT COUNT(*) FROM provider WHERE provider_no=?)
      + (SELECT COUNT(*) FROM providersite WHERE provider_no=?)`, [providerNo, providerNo]) === '0', 'Batch provider remains');
  }
}

function batchFixture(s, tag) {
  const { sql, marker, provider } = s;
  const fixture = { providerNo: unusedProviderNo(sql), demos: [], marker, tag };
  s.cleanup(() => cleanupBatch(sql, fixture));
  const p = fixture.providerNo;
  sql.transaction([
    { query: `INSERT INTO provider (provider_no,last_name,first_name,provider_type,specialty,sex,ohip_no,rma_no,status,
      lastUpdateUser,lastUpdateDate) VALUES (?,?,?,'doctor','','F',?,'','1',?,NOW())`,
    parameters: [p, marker, `Batch ${tag}`, String(randomInt(100000, 1000000)), provider] },
    { query: 'INSERT INTO providersite (provider_no,site_id) SELECT ?,site_id FROM providersite WHERE provider_no=?',
      parameters: [p, provider] },
  ]);
  for (const suffix of ['a', 'b']) {
    fixture.demos.push(h.insertId(sql, `INSERT INTO demographic (last_name,first_name,year_of_birth,month_of_birth,
        date_of_birth,sex,patient_status,provider_no,hc_type,province,roster_status,lastUpdateDate)
      VALUES (?,'Batch','1975','03','04','M','AC',?,'ON','ON','NR',NOW())`, `${tag} patient`, [`${marker}-${tag}${suffix}`, provider]));
  }
  for (const demo of fixture.demos) {
    sql.execute(`INSERT INTO batch_billing (demographic_no,billing_provider_no,service_code,dxcode,create_date,creator)
      VALUES (?,?,?,?,NOW(),?)`, [demo, p, CODE, DX, provider]);
  }
  check(sql.value('SELECT COUNT(*) FROM batch_billing WHERE billing_provider_no=?', [p]) === '2', 'Batch rows were not created');
  return fixture;
}

const batchBox = (frame, demo) => frame.locator(`input[name="bill"][value*=";${demo};"]`);
const batchBadge = (frame, demo) => frame.locator('tr', { has: batchBox(frame, demo) }).locator('.batch-billing-refused');

async function openBatchList(admin, providerNo) {
  const batch = await openAdminFrame(admin, '/billing/CA/ON/BatchBill?service_code=all', 'select[name="providers"]');
  await frameNavigation(admin, batch, () => batch.locator('select[name="providers"]').selectOption(providerNo));
  return batch;
}

async function refusalText(frame) {
  const refusal = frame.locator('#batchBillingRefusal');
  return await refusal.count() ? flat(await refusal.innerText()) : '';
}

async function bodyText(frame) {
  return flat(await frame.locator('body').innerText());
}

async function stepA12(s, administration) {
  const { sql } = s;
  const fixture = batchFixture(s, 'A12');
  const [kept, gone] = fixture.demos;
  const claims = () => sql.value(`SELECT COUNT(*) FROM billing_on_cheader1 WHERE demographic_no IN (?,?)
    OR provider_no=?`, [...fixture.demos, fixture.providerNo]);
  const admin = await administration();
  const batch = await openBatchList(admin, fixture.providerNo);
  for (const demo of fixture.demos) {
    check(await batchBox(batch, demo).count() === 1, 'The batch list does not show both owned rows (precondition)');
    await batchBox(batch, demo).check();
  }
  // The patient record of one ticked row is deleted while the page is open.
  sql.execute('DELETE FROM demographic WHERE demographic_no=? AND last_name=?', [gone, `${s.marker}-A12b`]);
  check(sql.value('SELECT COUNT(*) FROM demographic WHERE demographic_no=?', [gone]) === '0', 'The patient record was not deleted');
  await frameNavigation(admin, batch, () => batch.locator('input[type="button"].btn-primary').click());
  const expected = format(ROWS_NOT_FOUND, '1', '2');
  const shown = await refusalText(batch);
  check(shown.includes(expected), 'Generate did not explain the missing patient record (billing.batchbilling.rowsNotFound); '
    + (shown.includes('not confirmed as billed') ? 'the generic notBilled banner appeared' : 'the expected refusal was absent'));
  check(await batchBadge(batch, gone).count() === 1 && flat(await batchBadge(batch, gone).innerText()) === ROW_NOT_FOUND,
    `The row whose patient record is gone is not marked "${ROW_NOT_FOUND}"`);
  check(!(await batchBox(batch, gone).isChecked()), 'The row whose patient record is gone came back ticked');
  check(await batchBox(batch, kept).isChecked() && await batchBadge(batch, kept).count() === 0,
    'The other selected row did not come back ticked and unmarked');
  check(claims() === '0', `The refused batch billed ${claims()} claim(s)`);
}

async function stepA13(s, administration) {
  const { sql, config } = s;
  const fixture = batchFixture(s, 'A13');
  const [removed, other] = fixture.demos;
  const p = fixture.providerNo;
  const countQueued = 'SELECT COUNT(*) FROM batch_billing WHERE demographic_no=? AND billing_provider_no=?';
  const admin = await administration();
  const batch = await openBatchList(admin, fixture.providerNo);
  // A second window on the same list, opened before the first removes anything.
  const stale = await s.context.newPage();
  try {
    await h.gotoApp(stale, config.baseUrl, `/billing/CA/ON/BatchBill?provider_no=${encodeURIComponent(fixture.providerNo)}`
      + '&service_code=all');
    for (const demo of fixture.demos) {
      check(await batchBox(stale, demo).count() === 1, 'The second window does not list both owned rows (precondition)');
    }
    await batchBox(batch, removed).check();
    const first = await h.withExpectedDialogs(admin, () => frameNavigation(admin, batch,
      () => batch.locator('input[type="button"].btn-secondary').click()));
    check(first.length === 1 && first[0].text === REMOVE_CONFIRM, 'Remove did not ask once before removing');
    await expectValue(sql, countQueued, '0', 'The first window did not remove the row (precondition)', [removed, p]);

    // The second window still shows that row: post the same removal again, with the other row.
    for (const demo of fixture.demos) await batchBox(stale, demo).check();
    const second = await h.withExpectedDialogs(stale, () => navigation(stale,
      () => stale.locator('input[type="button"].btn-secondary').click()));
    check(second.length === 1 && second[0].text === REMOVE_CONFIRM, 'Remove in the second window did not ask once');
    const shown = await refusalText(stale);
    if (!shown.includes(ROW_NOT_IN_BATCH)) {
      const body = await bodyText(stale);
      check(false, 'Removing a row already removed did not explain it (billing.batchbilling.rowNotInBatch); '
        + (body ? 'the page showed a different response' : 'the page was blank'));
    }
    check(await batchBox(stale, other).count() === 1 && await batchBox(stale, other).isChecked(),
      'The other selected row did not come back ticked');
    check(await batchBox(stale, removed).count() === 0, 'The row removed in the first window is listed again');
    check(sql.value(countQueued, [other, p]) === '1', 'The refused removal removed the other row from the batch');
  } finally {
    if (!stale.isClosed()) await stale.close();
  }
}

/* ---------- B3: an RA file that repeats a payment date ---------- */

async function stepB3(s, administration) {
  const { sql, marker } = s;
  const documentDir = directory('RA_DOCUMENT_DIR', DEFAULT_DOCUMENT_DIR);
  const edtInbox = directory('RA_EDT_INBOX', DEFAULT_EDT_INBOX);
  const raName = `PPW${marker.slice('FAKE-PW'.length)}.001`;
  for (const dir of [documentDir, edtInbox]) check(!fs.existsSync(path.join(dir, raName)), 'The RA file name is already in use');
  check(sql.value('SELECT COUNT(*) FROM raheader WHERE filename=?', [raName]) === '0', 'The RA header name is in use');
  const fee = scheduleFee(sql, CODE);
  const fixture = createBillingFixture(s);
  const raIds = () => sql.rows('SELECT raheader_no FROM raheader WHERE filename=?', [raName]).map(r => Number(r[0]));
  let bytes = null;
  s.cleanup(() => {
    for (const id of raIds()) {
      assertOwnedRemittance(sql, { id, name: raName, marker, claimIds: fixture.headerIds, ohipNo: fixture.ohipNo });
      sql.transaction([
        { query: 'DELETE FROM billing_on_premium WHERE raheader_no=?', parameters: [id] },
        { query: 'DELETE FROM radetail WHERE raheader_no=?', parameters: [id] },
        { query: 'DELETE FROM raheader WHERE raheader_no=? AND filename=?', parameters: [id, raName] },
      ]);
      check(sql.value(`SELECT (SELECT COUNT(*) FROM billing_on_premium WHERE raheader_no=?)
        + (SELECT COUNT(*) FROM radetail WHERE raheader_no=?)`, [id, id]) === '0', 'Owned RA detail or premium rows remain');
    }
    check(raIds().length === 0, 'The owned RA rows were not removed');
    for (const dir of [documentDir, edtInbox]) {
      const file = path.join(dir, raName);
      if (fs.existsSync(file)) {
        check(bytes, 'An RA file appeared without an owned upload');
        retireOwnedFile(file, found => found.equals(bytes));
      }
      check(!fs.existsSync(file), 'The uploaded RA file was not removed');
    }
  });
  const items = ['B3A', 'B3B'].map(tag => fixture.addClaim({ tag, date: RA_CLAIM_DATE, status: 'B', items: [{ code: CODE, fee }] }));
  // Two HR1 groups on one payment date, one claim each; the second group's claim number is its own.
  const groups = items.map(claim => buildRemittance({ owned: fixture, marker,
    claims: [{ id: claim.id, code: CODE, fee, paid: fee, error: '' }] }).text);
  groups[1] = groups[1].replace(/^(HR[45])PW000000001/gm, '$1PW000000002');
  const text = groups.join('');
  check((text.match(new RegExp(`^HR1.{18}${RA_PAYMENT_DATE}`, 'gm')) || []).length === 2,
    'The synthetic RA does not hold two HR1 groups on one payment date');
  bytes = Buffer.from(text, 'latin1');

  const admin = await administration();
  const { frame, status } = await uploadMohFile(s, admin, raName, text, '/servlet/io.github.carlos_emr.DocumentUploadServlet');
  check(status === 200, `The RA upload answered HTTP ${status}`);
  await raRow(frame, marker).first().waitFor({ state: 'visible', timeout: 30000 });
  const ids = raIds();
  check(ids.length === 1, `The RA import wrote ${ids.length} raheader rows for the file, not one`);
  const details = sql.rows('SELECT billing_no FROM radetail WHERE raheader_no=? ORDER BY billing_no', [ids[0]]).map(r => r[0]);
  check(details.length === items.length, `The RA import kept ${details.length} of the ${items.length} RA items: the second HR1 `
    + `group on payment date ${RA_PAYMENT_DATE} was ${details.length < items.length ? 'dropped' : 'duplicated'}`);
  check(items.every(claim => details.includes(claim.id)), 'The radetail rows do not name both claims');
}

/* ---------- C7: Payments Received from the legacy Administration page ---------- */

async function stepC7(s) {
  const { context, config } = s;
  const contextPath = config.baseUrl.pathname.replace(/\/+$/, '');
  const legacy = await context.newPage();
  let popup;
  try {
    await h.gotoApp(legacy, config.baseUrl, '/admin/ViewAdmin');
    const link = legacy.locator('a[onclick*="/billing/CA/ON/BillingONPayment"]').first();
    check(await link.count() === 1, 'The legacy Administration page offers no Payments Received link (precondition)');
    [popup] = await Promise.all([
      context.waitForEvent('page', { timeout: 20000 }),
      link.click(),
    ]);
    // window.open() reports no URL until the popup's first navigation has started.
    const deadline = Date.now() + 20000;
    while (!/^https?:/.test(popup.url()) && Date.now() < deadline) await new Promise(resolve => setTimeout(resolve, 100));
    check(/^https?:/.test(popup.url()), 'The Payments Received popup never started loading a page');
    await popup.waitForLoadState('domcontentloaded', { timeout: 20000 });
    const opened = new URL(popup.url()).pathname;
    check(opened === `${contextPath}/billing/CA/ON/BillingONPayment`,
      opened === '/billing/CA/ON/BillingONPayment' ? 'Payments Received opened the root URL outside the context path'
        : 'Payments Received opened an unexpected path');
    await popup.locator('form[name="billingPaymentForm"]').waitFor({ timeout: 20000 });
    await h.assertNotErrorPage(popup, 'Payments Received');
  } finally {
    if (popup && !popup.isClosed()) await popup.close();
    if (!legacy.isClosed()) await legacy.close();
  }
}

/* ---------- C9: billing status report filtered by visit location ---------- */

async function stepC9(s) {
  const { sql, patient, provider, config } = s;
  const fee = scheduleFee(sql, CODE);
  const date = isoDay(new Date(Date.now() - 2 * 24 * 3600 * 1000));
  const location = sql.value(`SELECT clinic_location_no FROM clinic_location WHERE clinic_location_no REGEXP '^[0-9]{4}$'
    AND clinic_location_no<>'0000' ORDER BY clinic_location_no LIMIT 1`);
  check(/^\d{4}$/.test(location), 'No visit location is configured (precondition)');
  const createPaidClaim = facility => {
    const bill = seedOwnedBill(s, { payProgram: 'HCP', status: 'O', code: CODE, fee, date });
    sql.transaction([
      { query: 'UPDATE billing_on_cheader1 SET facilty_num=? WHERE id=? AND demographic_no=?',
        parameters: [facility, bill.headerId, patient] },
      { query: `INSERT INTO billing_on_payment (billing_no,pay_date,creator,total_payment,total_discount,total_refund,total_credit)
        VALUES (?,NOW(),?,?,0.00,0.00,0.00)`, parameters: [bill.headerId, provider, fee] },
    ]);
    return bill;
  };
  const bill = createPaidClaim(location);
  const elsewhere = createPaidClaim('0000');
  const page = await s.context.newPage();
  try {
    // A saved link: the report's own form always adds the service-code and billing-form filters.
    const params = new URLSearchParams({ billType: 'HCP', statusType: 'O', providerview: bill.provider, xml_vdate: date,
      xml_appointment_date: date, demographicNo: patient, xml_location: location });
    await h.gotoApp(page, config.baseUrl, `/billing/CA/ON/ViewBillingONStatus?${params}`);
    const failure = flat((await page.locator('.alert-heading').allInnerTexts()).join(' | '));
    check(!/claim file generation failed|could not be loaded/i.test(failure),
      failure.includes('OHIP claim file generation failed') ? 'The status report showed "OHIP claim file generation failed"'
        : 'The billing status report could not be loaded');
    const invoiceRows = id => page.locator('#bListTable tbody tr').filter({ has: page.getByRole('link', { name: id, exact: true }) });
    check(await invoiceRows(bill.headerId).count() === 1, 'The status report does not list the owned claim exactly once');
    check(await invoiceRows(elsewhere.headerId).count() === 0, 'The status report includes a claim from another location');
    await h.assertNotErrorPage(page, 'billing status report');
  } finally {
    if (!page.isClosed()) await page.close();
  }
}

/* ---------- C11: third-party payments with an unconfirmed payment ---------- */

async function stepC11(s) {
  const { sql, patient, provider } = s;
  const date = isoDay(new Date(Date.now() - 2 * 24 * 3600 * 1000));
  const bill = seedOwnedBill(s, { payProgram: 'PAT', status: 'P', code: CODE, fee: '100.00', date });
  // An OSCAR 19 shaped payment: zero totals, its amount in a linked ext row that does not add up
  // to the header's paid, so its amount cannot be confirmed.
  sql.execute('UPDATE billing_on_cheader1 SET paid=50.00 WHERE id=? AND demographic_no=?', [bill.headerId, patient]);
  const paymentId = h.insertId(sql, `INSERT INTO billing_on_payment (billing_no,pay_date,creator,total_payment,total_discount,
      total_refund,total_credit) VALUES (?,NOW(),?,0.00,0.00,0.00,0.00)`, 'payment', [bill.headerId, provider]);
  sql.execute(`INSERT INTO billing_on_ext (billing_no,demographic_no,key_val,value,date_time,status,payment_id)
    VALUES (?,?,'payment','30.00',NOW(),'1',?)`, [bill.headerId, patient, paymentId]);
  const history = await openHistory(s);
  let correction;
  let payments;
  try {
    correction = await openCorrection(s, history, bill.headerId);
    const link = correction.locator('#thirdPartyPymnt a', { hasText: 'Payments List' });
    check(await link.count() === 1, 'The correction page offers no Payments List (precondition)');
    payments = await s.popup(correction, link, 'issue-7141-payments');
    await payments.locator('body').waitFor();
    const note = payments.locator('p', { hasText: 'Some payments' });
    check(await note.count() === 1, 'The payments page shows no note for the unconfirmed payment (precondition)');
    const text = flat(await note.innerText());
    check(!/imported/i.test(text), 'The note calls the unconfirmed payment imported');
    check(text.includes(UNCONFIRMED_NOTE), 'The note does not explain why the amount is not shown');
  } finally {
    for (const page of [payments, correction, history]) if (page && !page.isClosed()) await page.close();
  }
}

/* ---------- D5: GST control refuses a blank or non-numeric percent with a message ---------- */

const GST_ROWS = 'SELECT id, gstFlag, gstPercent FROM gstControl ORDER BY id';

// The suite manifest requires exclusive access to this clinic-wide configuration table.
function restoreGst(sql, snapshot) {
  const expected = JSON.stringify(snapshot);
  if (JSON.stringify(sql.rows(GST_ROWS)) === expected) return;
  sql.transaction([{ query: 'DELETE FROM gstControl', parameters: [] },
    ...snapshot.map(parameters => ({ query: 'INSERT INTO gstControl (id,gstFlag,gstPercent) VALUES (?,?,?)', parameters }))]);
  check(JSON.stringify(sql.rows(GST_ROWS)) === expected, 'The gstControl rows were not restored');
}

async function stepD5(s, administration) {
  const { sql } = s;
  const snapshot = sql.rows(GST_ROWS);
  const before = JSON.stringify(snapshot);
  s.cleanup(() => restoreGst(sql, snapshot));
  const admin = await administration();
  const frame = await adminFrame(admin, '/admin/GstControl', '#gstPercent');
  const failed = [];
  for (const value of ['', 'abc']) {
    await frame.locator('#gstPercent').fill(value);
    await navigates(admin, frame, frame.locator('input[type="submit"][value="save"]'));
    await frame.locator('#gstPercent').waitFor();
    const errors = frame.locator('#gstControlErrors');
    const label = value ? 'abc' : 'blank';
    if (await errors.count() !== 1 || !flat(await errors.innerText()).includes(GST_NOT_SAVED)) {
      failed.push(`${label} percent was dropped without the explanatory #gstControlErrors message`);
    }
    check(JSON.stringify(sql.rows(GST_ROWS)) === before, `Saving ${label} changed the GST control rows`);
  }
  check(!failed.length, failed.join(', '));
}

async function workflow(s) {
  let admin;
  const administration = async () => {
    if (!admin || admin.isClosed()) admin = await openAdministration(s);
    return admin;
  };
  const steps = stepRunner(s);
  await steps.run('7141-A4 the hospital billing Confirmation shows the chosen SLI code', () => stepA4(s));
  await steps.run('7141-A5 a claim file that fails validation releases its batch number', () => stepA5(s));
  await steps.run('7141-A11 an INR update with no billing INR number keeps the popup open with the error',
    () => stepA11(s, administration));
  await steps.run('7141-A12 batch billing names a row whose patient record is gone and bills nothing',
    () => stepA12(s, administration));
  await steps.run('7141-A13 removing a batch row already removed explains it and keeps the other selections',
    () => stepA13(s, administration));
  await steps.run('7141-B3 an RA file that repeats a payment date imports every group\'s details',
    () => stepB3(s, administration));
  await steps.run('7141-C7 Payments Received opens under the context path', () => stepC7(s));
  await steps.run('7141-C9 the billing status report filtered by visit location lists the claim', () => stepC9(s));
  await steps.run('7141-C11 the third-party payments note does not call an unconfirmed payment imported', () => stepC11(s));
  await steps.run('7141-D5 GST control says why a blank or non-numeric percent was not saved',
    () => stepD5(s, administration));
  steps.finish();
}

if (require.main === module) runWorkflow(NAME, workflow, { openPatient: true });

module.exports = { workflow, cleanupBatch, assertReleased, restoreGst, stepRunner, diskOutputs, retireDiskOutputs, rejectionRows, firstBatchNames, filenameReservations };
