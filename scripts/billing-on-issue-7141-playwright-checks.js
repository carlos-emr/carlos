#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */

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
  checkedDiskDirectory, generateProviderDisk, isoDate, removeOwnedFiles,
} = require('./billing-on-group-disk-zero-total-playwright-checks');
const { buildRemittance, uploadMohFile, raRow, assertOwnedRemittance } = require('./billing-on-ra-import-playwright-checks');
const { createBillingFixture, openAdministration, openAdminFrame } = require('./billing-on-ohip-simulation-report-playwright-checks');
const { seedOwnedBill, openHistory, openCorrection } = require('./billing-on-invoice-third-party-playwright-checks');
const { adminFrame, navigates } = require('./billing-on-admin-config-playwright-checks');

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
  h.assert(path.isAbsolute(dir) && fs.statSync(dir).isDirectory(), `${env} must name an existing directory`);
  return fs.realpathSync(dir);
}

/**
 * Runs each step through s.step but keeps going after a failure, so one run reports every fix.
 * A failure's late browser signals are dropped from the recorder so they are not charged to the
 * next step; an interruption (SIGINT/SIGTERM) still stops the run at once.
 */
function stepRunner(s) {
  const failures = [];
  const lists = Object.keys(s.recorder).filter(key => Array.isArray(s.recorder[key]));
  return {
    async run(label, body) {
      const marks = Object.fromEntries(lists.map(key => [key, s.recorder[key].length]));
      try {
        await s.step(label, body);
      } catch (error) {
        if (error && typeof error.exitCode === 'number' && /^Interrupted by SIG/.test(error.message || '')) throw error;
        await new Promise(resolve => setTimeout(resolve, 500));
        for (const key of lists) s.recorder[key].splice(marks[key]);
        const message = flat((error && error.message) || error);
        failures.push({ label, message });
        console.log(`  FAIL ${NAME}: ${label} -- ${message}`);
      }
    },
    finish() {
      if (!failures.length) return;
      const ids = failures.map(failure => failure.label.split(' ')[0]);
      throw h.markFailedStep(new Error(`${failures.length} of ${STEP_COUNT} steps failed: ${ids.join(', ')}`),
        failures[0].label);
    },
  };
}

function scheduleFee(sql, code) {
  const fee = sql.value(`SELECT value FROM billingservice WHERE service_code=${h.sqlString(code)} AND region='ON'
    AND billingservice_date<=CURDATE() ORDER BY billingservice_date DESC LIMIT 1`);
  h.assert(/^\d+(\.\d+)?$/.test(fee) && Number(fee) > 0, `${code} has no positive Ontario fee`);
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

async function pickServiceDate(page) {
  await page.locator('#trigger').click();
  const calendar = page.locator('.flatpickr-calendar.open');
  await calendar.waitFor({ state: 'visible' });
  await calendar.locator('.flatpickr-day.today').click();
  await page.locator('form[name="titlesearch"] b').first().click();
  await calendar.waitFor({ state: 'hidden' });
}

async function fillBill(page, { admission, provider }) {
  await page.locator('input[name="serviceDate0"]').fill(CODE);
  await page.locator('input[name="serviceUnit0"]').fill('1');
  await page.locator('input[name="dxCode"]').fill(DX);
  await page.locator('input[name="xml_vdate"]').fill(admission);
  await page.keyboard.press('Escape');
  const select = page.locator('select[name="xml_provider"]');
  if (await select.inputValue() === '000000') {
    const options = await select.locator('option').evaluateAll(entries => entries.map(entry => entry.value));
    const physician = options.includes(provider) ? provider : options.find(value => value !== '000000');
    h.assert(physician, 'No billing physician is offered on page 1');
    await select.selectOption(physician);
  }
}

async function nextToConfirmation(page) {
  await navigation(page, () => page.locator('form[name="titlesearch"] [type="submit"][name="submit"]').click(), SAVE_ROUTE);
  await h.assertNotErrorPage(page, 'shortcut confirmation');
  h.assert(/Confirmation/.test(await page.locator('body').innerText()), 'Next did not show the Confirmation page');
}

/** The Confirmation's "SLI Code" value cell, read from its own two-cell row. */
async function sliShown(page) {
  const cells = await page.locator('tr').evaluateAll(rows => rows
    .filter(row => row.cells.length === 2 && row.cells[0].textContent.trim() === 'SLI Code')
    .map(row => row.cells[1].textContent));
  h.assert(cells.length === 1, 'The Confirmation page has no SLI Code row');
  return flat(cells[0]);
}

async function stepA4(s) {
  const { sql, patient, provider, master } = s;
  const claims = () => sql.value(`SELECT COUNT(*) FROM billing_on_cheader1 WHERE demographic_no=${patient}`);
  const before = claims();
  const admission = isoDay(new Date(Date.now() - 2 * 24 * 3600 * 1000));
  const page = await s.popup(master, master.locator('#hospitalBillingLink'), 'issue-7141-shortcut');
  try {
    await page.locator('form[name="titlesearch"]').waitFor();
    await pickServiceDate(page);
    await fillBill(page, { admission, provider });
    const sli = page.locator('select[name="xml_slicode"]');
    h.assert(await sli.locator('option[value="HOP "]').count() === 1, 'Page 1 offers no HOP SLI code');
    await sli.selectOption({ value: 'HOP ' });
    await nextToConfirmation(page);
    const shown = await sliShown(page);
    h.assert(shown === 'HOP', `The Confirmation's SLI Code row shows ${shown ? `"${shown}"` : 'nothing (blank)'},`
      + ' not the chosen SLI code HOP');

    // Back to Edit, choose N/A (the clinic number), Next: only now is it "Not Applicable".
    const dialogs = await h.withExpectedDialogs(page, async () => {
      await navigation(page, () => page.locator('input[type="submit"][name="button"][value="Back to Edit"]').click(), SAVE_ROUTE);
    });
    h.assert(dialogs.length === 1 && dialogs[0].type === 'confirm', 'Back to Edit did not ask once before returning');
    await page.locator('form[name="titlesearch"]').waitFor();
    await page.locator('input[name="xml_vdate"]').fill(admission);
    await page.keyboard.press('Escape');
    await page.locator('select[name="xml_slicode"]').selectOption({ index: 0 });
    await nextToConfirmation(page);
    const notApplicable = await sliShown(page);
    h.assert(notApplicable === 'Not Applicable',
      `The N/A SLI choice shows "${notApplicable}" on the Confirmation, not "Not Applicable"`);
    h.assert(claims() === before, 'Next wrote a claim before Save');
  } finally {
    if (!page.isClosed()) await page.close();
  }
}

/* ---------- A5: a rejected new claim file releases its batch number ---------- */

function ownedDisks(sql, fixture) {
  const p = h.sqlString(fixture.providerNo);
  return sql.rows(`SELECT d.id, d.ohipfilename FROM billing_on_diskname d WHERE d.groupno=${h.sqlString(fixture.groupNo)}
    AND EXISTS (SELECT 1 FROM billing_on_filename f WHERE f.disk_id=d.id AND f.providerno=${p})
    AND NOT EXISTS (SELECT 1 FROM billing_on_filename f WHERE f.disk_id=d.id AND (f.providerno IS NULL OR f.providerno<>${p}))`);
}

async function stepA5(s) {
  const { sql, patient, marker } = s;
  const q = h.sqlString;
  const diskDir = checkedDiskDirectory(process.env.OHIP_DISK_DIR || DEFAULT_DISK_DIR);
  const serviceDate = isoDate('GROUP_DISK_SERVICE_DATE', process.env.GROUP_DISK_SERVICE_DATE, '2003-02-03');
  const fee = scheduleFee(sql, CODE);
  const fixture = createBillingFixture(s);
  // Registered after the fixture, so it runs before the fixture's claim and provider cleanups.
  s.cleanup(() => {
    for (const [diskId, ohipFile] of ownedDisks(sql, fixture)) {
      const htmlFiles = sql.rows(`SELECT htmlfilename FROM billing_on_filename WHERE disk_id=${Number(diskId)}`)
        .map(row => row[0]).filter(Boolean);
      removeOwnedFiles(diskDir, [ohipFile, ...htmlFiles].filter(Boolean));
      sql.execute(`START TRANSACTION;
        DELETE r FROM billing_on_repo r JOIN billing_on_header hd ON hd.id=r.h_id
          WHERE r.category='billing_on_header' AND hd.disk_id=${Number(diskId)};
        DELETE FROM billing_on_header WHERE disk_id=${Number(diskId)};
        DELETE FROM billing_on_filename WHERE disk_id=${Number(diskId)};
        DELETE FROM billing_on_diskname WHERE id=${Number(diskId)}; COMMIT`);
    }
    h.assert(ownedDisks(sql, fixture).length === 0, 'The owned disk rows were not removed');
  });
  const claim = fixture.addClaim({ tag: 'A5', date: serviceDate, status: 'O', items: [{ code: CODE, fee }] });
  const [birth] = sql.rows(`SELECT year_of_birth, month_of_birth, date_of_birth FROM demographic WHERE demographic_no=${patient}`);
  // A blank date of birth is a fatal claim-file error (Header1: Date of birth missing or invalid).
  sql.execute(`UPDATE demographic SET year_of_birth='', month_of_birth='', date_of_birth=''
    WHERE demographic_no=${patient} AND last_name=${q(marker)}`);
  let page;
  try {
    page = await generateProviderDisk(s.context, s.config, s.recorder, { start: serviceDate, end: serviceDate },
      fixture.providerNo);
    const banner = page.locator('#ohip-generation-validation');
    h.assert(await banner.count() === 1 && (await banner.innerText()).includes('Date of birth missing or invalid'),
      'The diskette page did not report the rejected claim file (precondition)');
    const left = ownedDisks(sql, fixture);
    if (left.length) {
      const ids = left.map(([id]) => Number(id)).join(',');
      const counts = sql.value(`SELECT CONCAT_WS('|', (SELECT COUNT(*) FROM billing_on_filename WHERE disk_id IN (${ids})),
        (SELECT COUNT(*) FROM billing_on_header WHERE disk_id IN (${ids})))`).split('|');
      h.assert(false, `The rejected claim file kept its batch number: ${left.length} disk-name row(s) (${left.map(r => r[1])
        .join(', ')}), ${counts[0]} filename row(s) and ${counts[1]} batch-header row(s) are still there`);
    }
    h.assert(sql.value(`SELECT CONCAT_WS('|', status, header_id) FROM billing_on_cheader1 WHERE id=${claim.id}`) === 'O|0',
      'The rejected claim is no longer an unbilled claim');
  } finally {
    sql.execute(`UPDATE demographic SET year_of_birth=${q(birth[0])}, month_of_birth=${q(birth[1])},
      date_of_birth=${q(birth[2])} WHERE demographic_no=${patient} AND last_name=${q(marker)}`);
    if (page && !page.isClosed()) await page.close();
  }
}

/* ---------- A11: INR update with a blank billing INR number ---------- */

async function stepA11(s, administration) {
  const { sql, patient, provider, marker } = s;
  const q = h.sqlString;
  const ohip = sql.value(`SELECT ohip_no FROM provider WHERE provider_no=${q(provider)}`);
  let inrNo = '';
  s.cleanup(() => {
    if (!owned(inrNo)) return;
    sql.execute(`DELETE FROM billinginr WHERE billinginr_no=${inrNo} AND demographic_no=${patient}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM billinginr WHERE billinginr_no=${inrNo}`) === '0',
      'The owned INR billing row was not removed');
  });
  inrNo = h.insertId(sql, `INSERT INTO billinginr (demographic_no,demographic_name,hin,dob,provider_no,provider_ohip_no,
      provider_rma_no,creator,diagnostic_code,service_code,service_desc,billing_amount,billing_unit,createdatetime,status)
    VALUES (${patient},${q(`${marker},Workflow`)},'','19800102',${q(provider)},${q(ohip || '')},'',${q(provider)},'286','G271A',
      'INR management','13.05','1',NOW(),'N')`, 'INR billing');
  const stored = () => sql.value(`SELECT CONCAT_WS('|', status, diagnostic_code, service_code) FROM billinginr
    WHERE billinginr_no=${inrNo}`);

  const admin = await administration();
  const inr = await openAdminFrame(admin, '/billing/CA/ON/ViewInrReportINR?provider_no=all', 'select[name="provider"]');
  const row = inr.locator('tr').filter({ has: inr.locator(`input[name="inrbilling${inrNo}"]`) });
  h.assert(await row.count() === 1, 'The INR report does not list the owned INR row');
  const [popup] = await Promise.all([
    s.context.waitForEvent('page', { timeout: 20000 }),
    row.locator('a').first().click(),
  ]);
  try {
    // The form sits between table rows, so it has no box of its own: wait for it to exist.
    await popup.locator('form[name="serviceform"]').waitFor({ state: 'attached', timeout: 20000 });
    h.assert(await popup.locator('input[name="billinginr_no"]').inputValue() === inrNo,
      'The INR update form did not open the owned row');
    // A record without its number: the form posts the billing INR number blank.
    await popup.locator('input[name="billinginr_no"]').evaluate(input => { input.value = ''; });
    const closed = popup.waitForEvent('close', { timeout: 20000 }).then(() => 'closed', () => 'open');
    const shown = popup.getByText(INR_MISSING, { exact: true }).waitFor({ timeout: 20000 }).then(() => 'shown', () => 'absent');
    const posted = s.context.waitForEvent('response', { timeout: 20000, predicate: r => r.request().method() === 'POST'
      && new URL(r.url()).pathname.endsWith('/billing/CA/ON/inr/DbUpdateINRbilling') });
    await popup.locator('input[name="inraction"][value="update"]').click({ noWaitAfter: true });
    const response = await posted;
    h.assert(response.status() === 200, `The INR update answered HTTP ${response.status()}`);
    await Promise.race([closed, shown]);
    await new Promise(resolve => setTimeout(resolve, 300));
    h.assert(!popup.isClosed(), `The INR update popup closed as if the update had been saved; it never showed "${INR_MISSING}"`);
    h.assert(await shown === 'shown', `The INR update popup stayed open but does not show "${INR_MISSING}"`);
    h.assert(stored() === 'N|286|G271A', 'The refused INR update changed the INR row');
  } finally {
    if (!popup.isClosed()) await popup.close();
  }
}

/* ---------- A12 / A13: batch billing ---------- */

function unusedProviderNo(sql) {
  for (let attempt = 0; attempt < 20; attempt++) {
    const candidate = h.sqlString(String(randomInt(800000, 899999)));
    if (sql.value(`SELECT (SELECT COUNT(*) FROM provider WHERE provider_no=${candidate})
      + (SELECT COUNT(*) FROM providersite WHERE provider_no=${candidate})
      + (SELECT COUNT(*) FROM billing_on_cheader1 WHERE provider_no=${candidate})
      + (SELECT COUNT(*) FROM batch_billing WHERE billing_provider_no=${candidate})`) === '0') return candidate.slice(1, -1);
  }
  throw new Error('No unused provider number was found');
}

/** A FAKE- provider with two FAKE- patients in its batch billing list; all removed in cleanup. */
function batchFixture(s, tag) {
  const { sql, marker, provider } = s;
  const q = h.sqlString;
  const fixture = { providerNo: '', demos: [] };
  const lastName = suffix => `${marker}-${tag}${suffix}`;
  s.cleanup(() => {
    const demos = fixture.demos.length ? fixture.demos.join(',') : '0';
    const headers = sql.rows(`SELECT id FROM billing_on_cheader1 WHERE demographic_no IN (${demos})`).map(r => r[0]);
    const hIds = headers.length ? headers.map(Number).join(',') : '0';
    sql.execute(`DELETE FROM billing_on_transaction WHERE ch1_id IN (${hIds});
      DELETE FROM billing_on_ext WHERE billing_no IN (${hIds});
      DELETE FROM billing_on_item WHERE ch1_id IN (${hIds});
      DELETE FROM billing_on_cheader1 WHERE id IN (${hIds}) AND demographic_no IN (${demos});
      DELETE FROM batch_billing WHERE demographic_no IN (${demos})`);
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM billing_on_cheader1 WHERE demographic_no IN (${demos}))
      + (SELECT COUNT(*) FROM batch_billing WHERE demographic_no IN (${demos}))`) === '0',
    `The ${tag} claims or batch rows were not removed`);
    if (fixture.providerNo) {
      const p = q(fixture.providerNo);
      sql.execute(`DELETE FROM batch_billing WHERE billing_provider_no=${p};
        DELETE FROM providersite WHERE provider_no=${p};
        DELETE FROM provider WHERE provider_no=${p} AND last_name=${q(marker)}`);
      h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM provider WHERE provider_no=${p})
        + (SELECT COUNT(*) FROM providersite WHERE provider_no=${p})`) === '0', `The ${tag} provider was not removed`);
    }
    for (const [index, demo] of fixture.demos.entries()) {
      const suffix = 'ab'[index];
      sql.execute(`DELETE FROM demographicArchive WHERE demographic_no=${demo} AND last_name=${q(lastName(suffix))};
        DELETE FROM demographic WHERE demographic_no=${demo} AND last_name=${q(lastName(suffix))}`);
      h.assert(sql.value(`SELECT COUNT(*) FROM demographic WHERE demographic_no=${demo}`) === '0',
        `A ${tag} patient was not removed`);
    }
  });
  fixture.providerNo = unusedProviderNo(sql);
  const p = q(fixture.providerNo);
  sql.execute(`INSERT INTO provider (provider_no,last_name,first_name,provider_type,specialty,sex,ohip_no,rma_no,status,
      lastUpdateUser,lastUpdateDate) VALUES (${p},${q(marker)},${q(`Batch ${tag}`)},'doctor','','F',
      ${q(String(randomInt(100000, 999999)))},'','1',${q(provider)},NOW());
    INSERT INTO providersite (provider_no,site_id) SELECT ${p},site_id FROM providersite WHERE provider_no=${q(provider)}`);
  for (const suffix of ['a', 'b']) {
    fixture.demos.push(h.insertId(sql, `INSERT INTO demographic (last_name,first_name,year_of_birth,month_of_birth,
        date_of_birth,sex,patient_status,provider_no,hc_type,province,roster_status,lastUpdateDate)
      VALUES (${q(lastName(suffix))},'Batch','1975','03','04','M','AC',${q(provider)},'ON','ON','NR',NOW())`, `${tag} patient`));
  }
  for (const demo of fixture.demos) {
    sql.execute(`INSERT INTO batch_billing (demographic_no,billing_provider_no,service_code,dxcode,create_date,creator)
      VALUES (${demo},${p},${q(CODE)},${q(DX)},NOW(),${q(provider)})`);
  }
  h.assert(sql.value(`SELECT COUNT(*) FROM batch_billing WHERE billing_provider_no=${p}`) === '2',
    `The ${tag} batch rows were not created`);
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
  return flat(await frame.locator('body').innerText().catch(() => ''));
}

async function stepA12(s, administration) {
  const { sql } = s;
  const fixture = batchFixture(s, 'A12');
  const [kept, gone] = fixture.demos;
  const claims = () => sql.value(`SELECT COUNT(*) FROM billing_on_cheader1 WHERE demographic_no IN (${fixture.demos.join(',')})
    OR provider_no=${h.sqlString(fixture.providerNo)}`);
  const admin = await administration();
  const batch = await openBatchList(admin, fixture.providerNo);
  for (const demo of fixture.demos) {
    h.assert(await batchBox(batch, demo).count() === 1, 'The batch list does not show both owned rows (precondition)');
    await batchBox(batch, demo).check();
  }
  // The patient record of one ticked row is deleted while the page is open.
  sql.execute(`DELETE FROM demographic WHERE demographic_no=${gone} AND last_name=${h.sqlString(`${s.marker}-A12b`)}`);
  h.assert(sql.value(`SELECT COUNT(*) FROM demographic WHERE demographic_no=${gone}`) === '0', 'The patient record was not deleted');
  await frameNavigation(admin, batch, () => batch.locator('input[type="button"].btn-primary').click());
  const expected = format(ROWS_NOT_FOUND, '1', '2');
  const shown = await refusalText(batch);
  h.assert(shown.includes(expected), `Generate did not name the missing patient record (billing.batchbilling.rowsNotFound); `
    + `the batch page showed: ${shown ? `"${shown.slice(0, 300)}"` : `no refusal ("${(await bodyText(batch)).slice(0, 200)}")`}`);
  h.assert(await batchBadge(batch, gone).count() === 1 && flat(await batchBadge(batch, gone).innerText()) === ROW_NOT_FOUND,
    `The row whose patient record is gone is not marked "${ROW_NOT_FOUND}"`);
  h.assert(!(await batchBox(batch, gone).isChecked()), 'The row whose patient record is gone came back ticked');
  h.assert(await batchBox(batch, kept).isChecked() && await batchBadge(batch, kept).count() === 0,
    'The other selected row did not come back ticked and unmarked');
  h.assert(claims() === '0', `The refused batch billed ${claims()} claim(s)`);
}

async function stepA13(s, administration) {
  const { sql, config } = s;
  const fixture = batchFixture(s, 'A13');
  const [removed, other] = fixture.demos;
  const p = h.sqlString(fixture.providerNo);
  const queued = demo => sql.value(`SELECT COUNT(*) FROM batch_billing WHERE demographic_no=${demo} AND billing_provider_no=${p}`);
  const admin = await administration();
  const batch = await openBatchList(admin, fixture.providerNo);
  // A second window on the same list, opened before the first removes anything.
  const stale = await s.context.newPage();
  try {
    await h.gotoApp(stale, config.baseUrl, `/billing/CA/ON/BatchBill?provider_no=${encodeURIComponent(fixture.providerNo)}`
      + '&service_code=all');
    for (const demo of fixture.demos) {
      h.assert(await batchBox(stale, demo).count() === 1, 'The second window does not list both owned rows (precondition)');
    }
    await batchBox(batch, removed).check();
    const first = await h.withExpectedDialogs(admin, () => frameNavigation(admin, batch,
      () => batch.locator('input[type="button"].btn-secondary').click()));
    h.assert(first.length === 1 && first[0].text === REMOVE_CONFIRM, 'Remove did not ask once before removing');
    await expectValue(sql, `SELECT COUNT(*) FROM batch_billing WHERE demographic_no=${removed} AND billing_provider_no=${p}`,
      '0', 'The first window did not remove the row (precondition)');

    // The second window still shows that row: post the same removal again, with the other row.
    for (const demo of fixture.demos) await batchBox(stale, demo).check();
    const second = await h.withExpectedDialogs(stale, () => navigation(stale,
      () => stale.locator('input[type="button"].btn-secondary').click()));
    h.assert(second.length === 1 && second[0].text === REMOVE_CONFIRM, 'Remove in the second window did not ask once');
    const shown = await refusalText(stale);
    if (!shown.includes(ROW_NOT_IN_BATCH)) {
      const body = await bodyText(stale);
      h.assert(false, `Removing a row already removed did not explain it (billing.batchbilling.rowNotInBatch); the page `
        + `showed ${shown ? `"${shown.slice(0, 300)}"` : body ? `"${body.slice(0, 200)}"` : 'nothing (a blank page)'}`);
    }
    h.assert(await batchBox(stale, other).count() === 1 && await batchBox(stale, other).isChecked(),
      'The other selected row did not come back ticked');
    h.assert(await batchBox(stale, removed).count() === 0, 'The row removed in the first window is listed again');
    h.assert(queued(other) === '1', 'The refused removal removed the other row from the batch');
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
  for (const dir of [documentDir, edtInbox]) h.assert(!fs.existsSync(path.join(dir, raName)), 'The RA file name is already in use');
  h.assert(sql.value(`SELECT COUNT(*) FROM raheader WHERE filename=${h.sqlString(raName)}`) === '0', 'The RA header name is in use');
  const fee = scheduleFee(sql, CODE);
  const fixture = createBillingFixture(s);
  const raIds = () => sql.rows(`SELECT raheader_no FROM raheader WHERE filename=${h.sqlString(raName)}`).map(r => Number(r[0]));
  let bytes = null;
  s.cleanup(() => {
    for (const id of raIds()) {
      assertOwnedRemittance(sql, { id, name: raName, marker, claimIds: fixture.headerIds, ohipNo: fixture.ohipNo });
      sql.execute(`DELETE FROM billing_on_premium WHERE raheader_no=${id};
        DELETE FROM radetail WHERE raheader_no=${id};
        DELETE FROM raheader WHERE raheader_no=${id} AND filename=${h.sqlString(raName)}`);
    }
    h.assert(raIds().length === 0, 'The owned RA rows were not removed');
    for (const dir of [documentDir, edtInbox]) {
      const file = path.join(dir, raName);
      if (fs.existsSync(file)) {
        h.assert(bytes, 'An RA file appeared without an owned upload');
        retireOwnedFile(file, found => found.equals(bytes));
      }
      h.assert(!fs.existsSync(file), 'The uploaded RA file was not removed');
    }
  });
  const items = ['B3A', 'B3B'].map(tag => fixture.addClaim({ tag, date: RA_CLAIM_DATE, status: 'B', items: [{ code: CODE, fee }] }));
  // Two HR1 groups on one payment date, one claim each; the second group's claim number is its own.
  const groups = items.map(claim => buildRemittance({ owned: fixture, marker,
    claims: [{ id: claim.id, code: CODE, fee, paid: fee, error: '' }] }).text);
  groups[1] = groups[1].replace(/^(HR[45])PW000000001/gm, '$1PW000000002');
  const text = groups.join('');
  h.assert((text.match(new RegExp(`^HR1.{18}${RA_PAYMENT_DATE}`, 'gm')) || []).length === 2,
    'The synthetic RA does not hold two HR1 groups on one payment date');
  bytes = Buffer.from(text, 'latin1');

  const admin = await administration();
  const { frame, status } = await uploadMohFile(s, admin, raName, text, '/servlet/io.github.carlos_emr.DocumentUploadServlet');
  h.assert(status === 200, `The RA upload answered HTTP ${status}`);
  await raRow(frame, marker).first().waitFor({ state: 'visible', timeout: 30000 });
  const ids = raIds();
  h.assert(ids.length === 1, `The RA import wrote ${ids.length} raheader rows for the file, not one`);
  const details = sql.rows(`SELECT billing_no FROM radetail WHERE raheader_no=${ids[0]} ORDER BY billing_no`).map(r => r[0]);
  h.assert(details.length === items.length, `The RA import kept ${details.length} of the ${items.length} RA items: the second HR1 `
    + `group on payment date ${RA_PAYMENT_DATE} was ${details.length < items.length ? 'dropped' : 'duplicated'}`);
  h.assert(items.every(claim => details.includes(claim.id)), 'The radetail rows do not name both claims');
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
    h.assert(await link.count() === 1, 'The legacy Administration page offers no Payments Received link (precondition)');
    [popup] = await Promise.all([
      context.waitForEvent('page', { timeout: 20000 }),
      link.click(),
    ]);
    // window.open() reports no URL until the popup's first navigation has started.
    const deadline = Date.now() + 20000;
    while (!/^https?:/.test(popup.url()) && Date.now() < deadline) await new Promise(resolve => setTimeout(resolve, 100));
    h.assert(/^https?:/.test(popup.url()), 'The Payments Received popup never started loading a page');
    await popup.waitForLoadState('domcontentloaded', { timeout: 20000 }).catch(() => {});
    const opened = new URL(popup.url()).pathname;
    h.assert(opened === `${contextPath}/billing/CA/ON/BillingONPayment`,
      `Payments Received opened ${opened}, outside the context path ${contextPath}`);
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
  const q = h.sqlString;
  const fee = scheduleFee(sql, CODE);
  const date = isoDay(new Date(Date.now() - 2 * 24 * 3600 * 1000));
  const location = sql.value(`SELECT clinic_location_no FROM clinic_location WHERE clinic_location_no REGEXP '^[0-9]{4}$'
    AND clinic_location_no<>'0000' ORDER BY clinic_location_no LIMIT 1`);
  h.assert(/^\d{4}$/.test(location), 'No visit location is configured (precondition)');
  const bill = seedOwnedBill(s, { payProgram: 'HCP', status: 'O', code: CODE, fee, date });
  sql.execute(`UPDATE billing_on_cheader1 SET facilty_num=${q(location)} WHERE id=${bill.headerId} AND demographic_no=${patient}`);
  // The report lists paid claims: one payment row (removed with the bill by seedOwnedBill's cleanup).
  sql.execute(`INSERT INTO billing_on_payment (billing_no,pay_date,creator,total_payment,total_discount,total_refund,total_credit)
    VALUES (${bill.headerId},NOW(),${q(provider)},${fee},0.00,0.00,0.00)`);
  const page = await s.context.newPage();
  try {
    // A saved link: the report's own form always adds the service-code and billing-form filters.
    const params = new URLSearchParams({ billType: 'HCP', statusType: 'O', providerview: bill.provider, xml_vdate: date,
      xml_appointment_date: date, demographicNo: patient, xml_location: location });
    await h.gotoApp(page, config.baseUrl, `/billing/CA/ON/ViewBillingONStatus?${params}`);
    const failure = flat((await page.locator('.alert-heading').allInnerTexts()).join(' | '));
    h.assert(!/claim file generation failed|could not be loaded/i.test(failure),
      `The status report filtered by visit location ${location} showed "${failure}" instead of the claim`);
    const links = page.locator(`#bListTable a[href$="/billing/CA/ON/BillingONCorrection?billing_no=${bill.headerId}"]`);
    h.assert(await links.count() === 1, `The status report filtered by visit location ${location} does not list the owned claim`);
    await h.assertNotErrorPage(page, 'billing status report');
  } finally {
    if (!page.isClosed()) await page.close();
  }
}

/* ---------- C11: third-party payments with an unconfirmed payment ---------- */

async function stepC11(s) {
  const { sql, patient, provider } = s;
  const q = h.sqlString;
  const date = isoDay(new Date(Date.now() - 2 * 24 * 3600 * 1000));
  const bill = seedOwnedBill(s, { payProgram: 'PAT', status: 'P', code: CODE, fee: '100.00', date });
  // An OSCAR 19 shaped payment: zero totals, its amount in a linked ext row that does not add up
  // to the header's paid, so its amount cannot be confirmed.
  sql.execute(`UPDATE billing_on_cheader1 SET paid=50.00 WHERE id=${bill.headerId} AND demographic_no=${patient}`);
  const paymentId = h.insertId(sql, `INSERT INTO billing_on_payment (billing_no,pay_date,creator,total_payment,total_discount,
      total_refund,total_credit) VALUES (${bill.headerId},NOW(),${q(provider)},0.00,0.00,0.00,0.00)`, 'payment');
  sql.execute(`INSERT INTO billing_on_ext (billing_no,demographic_no,key_val,value,date_time,status,payment_id)
    VALUES (${bill.headerId},${patient},'payment','30.00',NOW(),'1',${paymentId})`);
  const history = await openHistory(s);
  let correction;
  let payments;
  try {
    correction = await openCorrection(s, history, bill.headerId);
    const link = correction.locator('#thirdPartyPymnt a', { hasText: 'Payments List' });
    h.assert(await link.count() === 1, 'The correction page offers no Payments List (precondition)');
    payments = await s.popup(correction, link, 'issue-7141-payments');
    await payments.locator('body').waitFor();
    const note = payments.locator('p', { hasText: 'Some payments' });
    h.assert(await note.count() === 1, 'The payments page shows no note for the unconfirmed payment (precondition)');
    const text = flat(await note.innerText());
    h.assert(!/imported/i.test(text), `The note calls the unconfirmed payment imported: "${text}"`);
    h.assert(text.includes(UNCONFIRMED_NOTE), `The note does not say why the amount is not shown: "${text}"`);
  } finally {
    for (const page of [payments, correction, history]) if (page && !page.isClosed()) await page.close();
  }
}

/* ---------- D5: GST control refuses a blank or non-numeric percent with a message ---------- */

async function stepD5(s, administration) {
  const { sql } = s;
  const read = () => JSON.stringify(sql.rows('SELECT id, gstFlag, gstPercent FROM gstControl ORDER BY id'));
  const snapshot = sql.rows('SELECT id, gstFlag, gstPercent FROM gstControl ORDER BY id');
  const before = JSON.stringify(snapshot);
  s.cleanup(() => {
    const ids = snapshot.map(([id]) => Number(id));
    sql.execute([`DELETE FROM gstControl WHERE id NOT IN (${ids.length ? ids.join(',') : '0'})`,
      ...snapshot.map(([id, flag, percent]) => `UPDATE gstControl SET gstFlag=${h.sqlString(flag)},
        gstPercent=${h.sqlString(percent)} WHERE id=${Number(id)}`)].join(';'));
    h.assert(read() === before, 'The gstControl rows were not restored');
  });
  const admin = await administration();
  const frame = await adminFrame(admin, '/admin/GstControl', '#gstPercent');
  for (const value of ['', 'abc']) {
    await frame.locator('#gstPercent').fill(value);
    await navigates(admin, frame, frame.locator('input[type="submit"][value="save"]'));
    await frame.locator('#gstPercent').waitFor();
    const errors = frame.locator('#gstControlErrors');
    const label = value ? `"${value}"` : 'a blank percent';
    h.assert(await errors.count() === 1, `Saving ${label} was dropped without a message: the page has no #gstControlErrors`);
    const text = flat(await errors.innerText());
    h.assert(text.includes(GST_NOT_SAVED), `Saving ${label} shows "${text}", not why nothing was saved`);
    h.assert(read() === before, `Saving ${label} changed the GST control rows`);
  }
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

module.exports = { workflow };
