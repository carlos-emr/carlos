#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * You may redistribute it and/or modify it under version 3 of the License,
 * or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * Browser check for issue #6994: an Ontario bonus (status I) claim is filed
 * without patient identity, and regenerating its file writes it the same way.
 *
 * A bonus claim is saved with no patient name, health number or date of birth.
 * Filing writes its HEH record with those fields blank and marks it B like
 * every claim. Before #6994 the blank date of birth was fatal and failed the
 * provider's whole file. Once that was fixed, regenerating the file took the B
 * claim for a patient claim and wrote the identity of the patient whose chart
 * it was entered from.
 *
 * Journey: Generate OHIP diskette for one owned provider holding a patient
 * claim and a bonus claim on the same service day; download the file and read
 * both claim headers; then use the rendered R button to regenerate the disk and
 * download it again. The claim records must not change, the bonus record must
 * carry no health number, version code or date of birth, and the patient record
 * must carry the chart's.
 *
 * Fixture: the billing-on-group-disk-zero-total fixture (three providers in a
 * unique group, run marker in every row), plus one bonus claim for its PAID
 * provider stored the way the bonus save stores it. Its comment carries the
 * PAID marker, so that fixture's cleanup removes it with the rest.
 *
 * Environment (docs/ui-tests/deb-install-validation.md section 6):
 *   BASE_URL, TEST_USER, TEST_PASSWORD, TEST_PIN, CHROME_PATH,
 *   MYSQL_HOST/USER/PASSWORD/DATABASE, OHIP_DISK_DIR (local HOME_DIR)
 * Optional, as for billing-on-group-disk-zero-total:
 *   GROUP_DISK_DEMOGRAPHIC_NO, GROUP_DISK_TEMPLATE_PROVIDER,
 *   GROUP_DISK_SERVICE_DATE, GROUP_DISK_PAID_CODE
 *   BONUS_CLAIM_CODE   service code billed by the bonus claim (default Q040A)
 */

const fs = require('node:fs');
const path = require('node:path');
const { randomBytes } = require('node:crypto');
const {
  assert, assertNotErrorPage, assertStrictPage, createRecorder, createSqlRunner, gotoApp,
  launchBrowser, login, newContext, readConfig, runCheck, sqlString, withExpectedDialogs,
} = require('./lib/playwright-harness');
const {
  isoDate, createFixture, checkedDiskDirectory, cleanupResources, generateProviderDisk,
} = require('./billing-on-group-disk-zero-total-playwright-checks');

/** HEH layout: "HEH", health number (10), version code (2), date of birth (8), claim number (8). */
const IDENTITY = [3, 23];
const CLAIM_NUMBER = [23, 31];

/** The claim records of a claim file: each HEH header with the HER and HET records that follow it. */
function claimRecords(text) {
  return text.split(/[\r\n]+/).filter((line) => /^HE[HRT]/.test(line));
}

function claimHeader(records, claimId) {
  const number = String(claimId).padStart(8, '0');
  const headers = records.filter((line) => line.startsWith('HEH') && line.slice(...CLAIM_NUMBER) === number);
  assert(headers.length === 1, `Expected one claim header for claim ${claimId}, found ${headers.length}`);
  return headers[0];
}

/** Adds the bonus claim to PAID, stored as the bonus save stores it, and returns its id. */
function addBonusClaim(db, state, serviceDate, code) {
  const { providerNo, ohipNo, headerId } = state.providers.PAID;
  const demographicNo = db.value(`SELECT demographic_no FROM billing_on_cheader1 WHERE id=${Number(headerId)}`);
  const comment = `${state.marker} PAID`;
  db.execute('INSERT INTO billing_on_cheader1 (header_id, transc_id, rec_id, hin, ver, dob, pay_program, payee,'
    + ' ref_num, facilty_num, admission_date, ref_lab_num, man_review, location, demographic_no, provider_no,'
    + ' appointment_no, demographic_name, sex, province, billing_date, billing_time, total, paid, status, comment1,'
    + ' visittype, provider_ohip_no, provider_rma_no, apptProvider_no, creator, clinic)'
    + ` VALUES (0, 'HE', 'H', '', '', '', 'HCP', 'P', '', '0000', NULL, '', '', '0000', ${Number(demographicNo)},`
    + ` ${sqlString(providerNo)}, 0, '', '', 'ON', ${sqlString(serviceDate)}, '09:30:00', 60.00, 0.00, 'I',`
    + ` ${sqlString(comment)}, '00', ${sqlString(ohipNo)}, '', ${sqlString(providerNo)}, ${sqlString(providerNo)}, '')`);
  const bonusId = db.value(`SELECT MAX(id) FROM billing_on_cheader1 WHERE provider_no=${sqlString(providerNo)}`
    + ` AND comment1=${sqlString(comment)} AND status='I'`);
  assert(/^\d+$/.test(bonusId) && bonusId !== headerId, 'could not seed the bonus claim');
  db.execute('INSERT INTO billing_on_item (ch1_id, transc_id, rec_id, service_code, fee, ser_num, service_date, dx, status)'
    + ` VALUES (${Number(bonusId)}, 'HE', 'T', ${sqlString(code)}, '60.00', '1', ${sqlString(serviceDate)}, '', 'I')`);
  return Number(bonusId);
}

/** The identity the claim file writes for a patient claim: the chart's health number, version code and date of birth. */
function chartIdentity(db, claimId) {
  const [hin, ver, year, month, day] = db.rows('SELECT d.hin, d.ver, d.year_of_birth, d.month_of_birth, d.date_of_birth'
    + ' FROM demographic d JOIN billing_on_cheader1 c ON c.demographic_no=d.demographic_no'
    + ` WHERE c.id=${Number(claimId)}`)[0];
  return `${hin}${String(ver || '').toUpperCase().padEnd(2, ' ').slice(0, 2)}`
    + `${year}${String(month).padStart(2, '0')}${String(day).padStart(2, '0')}`;
}

async function download(context, page, filename, diskDir) {
  const link = page.locator(`a[href*="filename=${encodeURIComponent(filename)}"]`).first();
  assert(await link.count() === 1, 'Diskette page is missing the generated download link');
  const response = await context.request.get(new URL(await link.getAttribute('href'), page.url()).toString(),
    { maxRedirects: 0 });
  assert(response.status() === 200, `OHIP download answered HTTP ${response.status()}`);
  const data = await response.body();
  await response.dispose();
  assert(data.equals(fs.readFileSync(path.join(diskDir, filename))), 'Download differs from the file on disk');
  return data.toString('latin1');
}

async function regenerate(page, filename) {
  const row = page.locator('tr').filter({ has: page.locator(`a[href*="filename=${encodeURIComponent(filename)}"]`) }).first();
  const [response] = await Promise.all([
    page.waitForResponse((r) => r.request().method() === 'POST'
      && new URL(r.url()).pathname.endsWith('/billing/CA/ON/ViewOnregenreport'), { timeout: 120000 }),
    withExpectedDialogs(page, () => row.locator('input[value="R"]').click()).then((dialogs) => {
      assert(dialogs.length === 1 && dialogs[0].type === 'confirm', 'Regeneration must ask for confirmation');
    }),
  ]);
  assert(response.status() === 200, `Regenerate request failed: HTTP ${response.status()}`);
  await page.waitForLoadState('domcontentloaded');
  await assertNotErrorPage(page, 'Regenerated OHIP disk');
  assert(await page.locator('form[name="form1"]').count() === 1,
    'Regeneration did not return to the diskette page; it failed (see the server log incident id)');
  // A claim refused by validation returns this same page (HTTP 200, form1 present) with the
  // banner, and leaves the file as it was: the byte comparisons below would then pass vacuously.
  // allInnerTexts() does not wait for an element, so a page without the banner costs nothing.
  const refusals = await page.locator('#ohip-generation-validation').allInnerTexts();
  assert(refusals.length === 0, `Regeneration was refused by claim validation: ${(refusals[0] || '').trim()}`);
}

function assertFiledClaims(db, records, claims, when) {
  const { bonusId, patientId, patientIdentity } = claims;
  const bonus = claimHeader(records, bonusId);
  const patient = claimHeader(records, patientId);
  assert(bonus.slice(...IDENTITY) === ' '.repeat(20),
    `${when}: the bonus claim carries a health number, version code or date of birth: "${bonus.slice(...IDENTITY)}"`);
  assert(!bonus.includes(patientIdentity.slice(0, 10)), `${when}: the bonus claim carries the patient's health number`);
  assert(patient.slice(...IDENTITY) === patientIdentity, `${when}: the patient claim does not carry the chart's identity`);
  assert(records.filter((line) => line.startsWith('HER')).length === 0, `${when}: an out-of-province record was written`);
  const statuses = db.rows(`SELECT id, status FROM billing_on_cheader1 WHERE id IN (${bonusId}, ${patientId}) ORDER BY id`);
  assert(statuses.length === 2 && statuses.every(([, status]) => status === 'B'), `${when}: both claims must be billed`);
}

async function main() {
  const config = readConfig();
  const serviceDate = isoDate('GROUP_DISK_SERVICE_DATE', process.env.GROUP_DISK_SERVICE_DATE, '2003-02-04');
  const window = { serviceDate, start: serviceDate, end: serviceDate };
  const paidCode = (process.env.GROUP_DISK_PAID_CODE || 'A007A').toUpperCase();
  assert(/^[A-Z]\d{3}[A-Z]$/.test(paidCode), `GROUP_DISK_PAID_CODE must look like A007A, got ${paidCode}`);
  const bonusCode = (process.env.BONUS_CLAIM_CODE || 'Q040A').toUpperCase();
  assert(/^[A-Z]\d{3}[A-Z]$/.test(bonusCode), `BONUS_CLAIM_CODE must look like Q040A, got ${bonusCode}`);
  const templateProvider = process.env.GROUP_DISK_TEMPLATE_PROVIDER || '999998';
  assert(/^\d{1,6}$/.test(templateProvider), 'GROUP_DISK_TEMPLATE_PROVIDER must be a provider number');
  const demographicNo = process.env.GROUP_DISK_DEMOGRAPHIC_NO || '';
  assert(!demographicNo || /^\d+$/.test(demographicNo), 'GROUP_DISK_DEMOGRAPHIC_NO must be numeric');
  const diskDir = checkedDiskDirectory(process.env.OHIP_DISK_DIR || '');

  const state = { providers: {}, headerIds: [], groupNo: '', marker: `PW6994-${randomBytes(8).toString('hex')}` };
  const recorder = createRecorder();
  let browser = null;
  const db = createSqlRunner(config.mysql);

  const run = async () => {
    createFixture(db, { templateProvider, window, paidCode, demographicNo, testUser: config.testUser }, state);
    const { PAID } = state.providers;
    const claims = {
      patientId: Number(PAID.headerId),
      bonusId: addBonusClaim(db, state, serviceDate, bonusCode),
      patientIdentity: chartIdentity(db, PAID.headerId),
    };

    browser = await launchBrowser(config);
    const context = await newContext(browser, config);
    await login(context, config, recorder);

    const page = await generateProviderDisk(context, config, recorder, window, PAID.providerNo);
    assert(await page.locator('#ohip-provider-validation').count() === 0, 'The owned provider was rejected');
    const disks = db.rows('SELECT d.id, d.ohipfilename FROM billing_on_diskname d JOIN billing_on_filename f ON f.disk_id=d.id'
      + ` WHERE d.groupno=${sqlString(state.groupNo)} AND f.providerno=${sqlString(PAID.providerNo)}`);
    assert(disks.length === 1, 'Expected exactly one disk for the owned provider');
    const [diskId, filename] = disks[0];
    const filed = claimRecords(await download(context, page, filename, diskDir));
    assert(filed.filter((line) => line.startsWith('HEH')).length === 2, 'Expected the patient claim and the bonus claim');
    assert(filed.filter((line) => line.startsWith('HET')).length === 2, 'Expected one item for each claim');
    assert(filed.some((line) => line.startsWith(`HET${bonusCode}`)), 'The bonus item is missing from the file');
    assertFiledClaims(db, filed, claims, 'Generated file');
    const summary = db.rows(`SELECT claimrecord, total FROM billing_on_filename WHERE disk_id=${Number(diskId)}`
      + ` AND providerno=${sqlString(PAID.providerNo)}`)[0];
    console.log(`  Generated: bonus claim ${claims.bonusId} filed without patient identity; patient claim with the chart's; both billed`);

    await gotoApp(page, config.baseUrl, '/billing/CA/ON/ViewBillingONMRI');
    await regenerate(page, filename);
    const regenerated = claimRecords(await download(context, page, filename, diskDir));
    assertFiledClaims(db, regenerated, claims, 'Regenerated file');
    assert(JSON.stringify(regenerated) === JSON.stringify(filed), 'Regeneration changed the claim records');
    assert(JSON.stringify(db.rows(`SELECT claimrecord, total FROM billing_on_filename WHERE disk_id=${Number(diskId)}`
      + ` AND providerno=${sqlString(PAID.providerNo)}`)[0]) === JSON.stringify(summary),
    'Regeneration changed the disk summary');
    console.log('  Regenerated: the claim records are unchanged; the bonus claim still carries no patient identity');

    await page.close();
    assertStrictPage(recorder);
    return { diskId: Number(diskId), bonusId: claims.bonusId };
  };

  const cleanup = async () => {
    await cleanupResources(browser, db, state, diskDir);
    // The fixture's cleanup removes every claim carrying the run marker; prove the bonus claim went with them.
    const verify = createSqlRunner(config.mysql);
    try {
      assert(verify.value(`SELECT COUNT(*) FROM billing_on_cheader1 WHERE comment1 LIKE ${sqlString(`${state.marker}%`)}`) === '0',
        'A fixture claim was left behind');
    } finally {
      verify.dispose();
    }
  };

  return { run, cleanup };
}

if (require.main === module) {
  (async () => {
    let handles = null;
    await runCheck({
      name: 'billing-on-bonus-claim-regenerate',
      run: async () => {
        handles = await main();
        return handles.run();
      },
      cleanup: async () => handles && handles.cleanup(),
    });
  })();
}

module.exports = { claimRecords, claimHeader, chartIdentity };
