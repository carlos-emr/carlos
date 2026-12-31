#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * BC Teleplan claim file simulation and generation, including upgrades with an obsolete setting.
 * The Activity List's Send link is never pressed. Nothing is sent to MSP.
 * User path: Schedule ▸ Administration ▸ Billing ▸ the Teleplan items (in the #dynamic-content
 * iframe). SimulateTeleplanFile: pick the owned billing physician ▸ Create Report (the claim report,
 * a dry run). GenerateTeleplanFile: pick the physician ▸ Create Report (writes the MSP file and its
 * HTML report into HOME_DIR, a billactivity row, the claims' billed status, their Teleplan log lines,
 * the submission links and the Teleplan sequence) ▸ the Activity List.
 * Asserted: the simulation lists exactly the owned claims and writes nothing; Generate writes one
 * batch of 4 claims whose MSP file on disk is the batch's stored file, a VS1 header and one C02
 * record per owned claim carrying its PHN and fee code. A conflicting PP registration must link
 * to correction, leave the other claims visible and refuse generation without changing state. After
 * correction, the PP newborn and WC registrations on screen must match their P102 fields. Then the claims are marked billed (B), each has
 * one Teleplan log line and one submission link to the batch, and the sequence moved; the Activity
 * List lists the batch and its files; a second simulation lists none of the billed claims.
 * The last three steps are #4439 defects, fixed with it: opening the generation page from the menu
 * (a GET) wrote a batch of its own (D3), and now neither the menu, a year link of the Activity List
 * nor a GET naming a physician writes one (that GET answers 405); the Activity List's file links
 * answered 404 (D5), and now return the batch's file as a download while a name no batch names, or
 * a path, is refused; the two menu labels were swapped (D4).
 * EXCLUSIVE: the batch number, the Teleplan sequence (property teleplan_sequence) and the
 * billactivity, log and link tables are clinic-wide. The check records them first and restores
 * them at the end: it deletes the billactivity, log and link rows written after the record and the
 * HOME_DIR files those batches name (only names in the batch file pattern, only inside HOME_DIR),
 * puts the sequence back (or removes it when it did not exist), and asserts all of it.
 * Needs HOME_DIR: the server's Teleplan output directory, readable and writable by this runner
 * (SKIP without it).
 * Fixtures: one billing physician (bc.createBillingPhysician; its practitioner number is unique, so
 * Generate for it takes the owned claims only) and four claims on the workflow's own FAKE
 * patient, made a BC patient. Cleanup deletes every BC billing row of the patient, then the
 * physician, and asserts each is gone. BC installs only (billregion=BC).
 */
const { authenticatedProbe } = require('./lib/authenticated-probe');
const { createHash } = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const bc = require('./lib/bc-billing-fixture');
const { revealAuditLink } = require('./lib/playwright-link-audit');
const { runWorkflow } = require('./lib/workflow-session');

const TIMEOUT = 60000;
const SIM_ROUTE = '/billing/CA/BC/SimulateTeleplanFile';
const GEN_ROUTE = '/billing/CA/BC/GenerateTeleplanFile';
// Published test PHN, also used by the Java 4.8 examples. Never use a real chart here.
const BC_PHN = '9012372173';
// Synthetic check-digit-valid alternative used only for a conflicting registration.
const OTHER_PHN = '9012372198';
const CLAIMS = [
  { code: '00100', amount: '23.00', stored: '23', wire: '0002300', dx: '780' },
  { code: '00110', amount: '31.50', stored: '31.5', wire: '0003150', dx: '250' },
  { code: '00120', amount: '10.00', stored: '10', wire: '0001000', dx: '780', insurer: 'PP', suffix: '66' },
  { code: '00130', amount: '15.00', stored: '15', wire: '0001500', dx: '250', insurer: 'WC', suffix: '00' },
];
const TOTAL = '79.50';
const SEQUENCE = 'teleplan_sequence';
// H, the month code, yyMMdd_HHmmss and the 3-digit batch number (GenerateTeleplanFileController), plus .html for the report.
const BATCH_FILE = /^H[0-9A-Z]\d{6}_\d{6}_\d{3}(\.html)?$/;

/** The step labels; one place, so the script and the manifest agree. */
const STEP = {
  openSim: 'Administration ▸ Billing ▸ the Teleplan simulation item opens the simulation form and lists the owned billing physician',
  simulate: 'the simulation for the owned physician lists exactly the owned claims and writes nothing',
  openGen: 'Administration ▸ Billing ▸ the Teleplan file item opens the generation form and lists the owned billing physician',
  generate: 'Create Report for the owned physician writes one batch whose MSP file holds exactly the owned claims, now billed and logged',
  activity: 'the Activity List lists the new batch with its MSP and HTML files',
  simAgain: 'a second simulation lists none of the billed claims',
  menuGet: 'opening the Teleplan file item from the menu writes no batch of its own',
  download: "the Activity List's MSP file link returns the file",
  labels: 'each Teleplan menu item is labelled for what it does',
};

/**
 * The fields of a C02 claim record this check compares, by position (TeleplanFileWriter.getClaimDetailRecord:
 * C02, data centre 5, sequence 7, payee 5, practitioner 5, PHN 10, ... fee item 5, amount 7 in cents, ...,
 * office number 7 = the billingmaster number).
 */
function c02(line) {
  return { payee: line.slice(15, 20), practitioner: line.slice(20, 25), phn: line.slice(25, 35), code: line.slice(51, 56),
    amount: line.slice(56, 63), office: line.slice(139, 146), insurer: line.slice(264, 266), registration: line.slice(266, 278) };
}

function homeDir() {
  return process.env.HOME_DIR ? path.resolve(process.env.HOME_DIR) : '';
}

/** Remove one batch file this run's batches named: only a batch file name, only inside HOME_DIR. */
function removeBatchFile(dir, name) {
  if (!name) return;
  h.assert(BATCH_FILE.test(name), `A batch written during the run names a file outside the batch pattern: ${JSON.stringify(name)}`);
  const file = path.join(dir, name);
  h.assert(path.dirname(file) === dir, 'A batch file resolves outside HOME_DIR');
  if (fs.existsSync(file)) fs.unlinkSync(file);
  h.assert(!fs.existsSync(file), `The batch file ${name} was not removed`);
}

/**
 * Record the clinic-wide Teleplan state and register its restore: the billactivity, log and link rows
 * written after the record and the HOME_DIR files of those batches are removed, and the sequence is put
 * back. Registered before the first write, so a failed step still restores. Each row is first proven to
 * be this run's (its batch written during the run, its claim one of `ownedMasters`).
 */
function recordTeleplanState(s, dir, ownedMasters) {
  const { sql } = s;
  const q = h.sqlString;
  const max = (table, column) => sql.value(`SELECT IFNULL(MAX(${column}),0) FROM ${table}`);
  const sequenceRows = () => JSON.stringify(sql.rows(`SELECT id, value FROM property WHERE name=${q(SEQUENCE)} ORDER BY id`));
  const before = {
    start: sql.value('SELECT NOW()'),
    activity: max('billactivity', 'id'),
    log: max('log_teleplantx', 'log_no'),
    link: max('teleplan_submission_link', 'id'),
    property: max('property', 'id'),
    sequence: sql.rows(`SELECT id, value FROM property WHERE name=${q(SEQUENCE)} ORDER BY id`),
  };
  before.sequenceJson = sequenceRows();
  s.cleanup(() => {
    const batches = sql.rows(`SELECT id, ohipfilename, htmlfilename, updatedatetime FROM billactivity WHERE id > ${before.activity}`);
    for (const [id, , , written] of batches) {
      h.assert(written >= before.start, `Batch ${id} was not written during this run; it is not the run's to remove`);
    }
    // The log and link rows are removed by id after the record, so first prove each is this run's: a log
    // row is an owned claim's line or a batch's VS1 header (logged without a claim), one header per
    // batch; a link joins one of the run's batches to an owned claim. A foreign row fails here instead.
    const batchIds = batches.map(([id]) => id).join(',') || '0';
    const foreignLogs = sql.value(`SELECT COUNT(*) FROM log_teleplantx WHERE log_no > ${before.log}
      AND NOT (billingmaster_no IN (${ownedMasters}) OR (billingmaster_no=0 AND claim LIKE 'VS1%'))`);
    h.assert(foreignLogs === '0', `${foreignLogs} Teleplan log row(s) written after the record are neither an owned claim's nor a batch header`);
    const headers = sql.value(`SELECT COUNT(*) FROM log_teleplantx WHERE log_no > ${before.log} AND billingmaster_no=0`);
    h.assert(Number(headers) === batches.length, `${headers} batch header log row(s) for ${batches.length} batch(es) written during the run`);
    const foreignLinks = sql.value(`SELECT COUNT(*) FROM teleplan_submission_link WHERE id > ${before.link}
      AND NOT (bill_activity_id IN (${batchIds}) AND billingmaster_no IN (${ownedMasters}))`);
    h.assert(foreignLinks === '0', `${foreignLinks} submission link(s) written after the record do not join the run's batches to owned claims`);
    for (const [, msp, html] of batches) {
      removeBatchFile(dir, msp);
      removeBatchFile(dir, html);
    }
    sql.execute([
      `DELETE FROM teleplan_submission_link WHERE id > ${before.link}`,
      `DELETE FROM log_teleplantx WHERE log_no > ${before.log}`,
      `DELETE FROM billactivity WHERE id > ${before.activity}`,
      `DELETE FROM property WHERE name=${q(SEQUENCE)} AND id > ${before.property}`,
      ...before.sequence.map(([id, value]) => `UPDATE property SET value=${q(value)} WHERE id=${id} AND name=${q(SEQUENCE)}`),
    ].join(';'));
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM billactivity WHERE id > ${before.activity})
      + (SELECT COUNT(*) FROM log_teleplantx WHERE log_no > ${before.log})
      + (SELECT COUNT(*) FROM teleplan_submission_link WHERE id > ${before.link})`) === '0', 'The Teleplan batch rows were not removed');
    h.assert(sequenceRows() === before.sequenceJson, 'The Teleplan sequence was not restored');
  });
  return { ...before, sequenceRows };
}

async function preflight({ sql }) {
  bc.requireBcBillingSchema(sql);
  const dir = homeDir();
  if (!dir || !fs.existsSync(dir) || !fs.statSync(dir).isDirectory()) {
    throw new h.SkipCheck('HOME_DIR (the server\'s Teleplan output directory, reachable from this runner) is required');
  }
}

async function workflow(s) {
  const { sql, patient } = s;
  const base = `${s.config.baseUrl.href.replace(/\/$/, '')}/`;
  const dir = homeDir();
  const physician = bc.createBillingPhysician(s);
  const phn = bc.makeBcPatient(s);
  bc.registerOwnedBcBillCleanup(s);
  const claims = CLAIMS.map(claim => ({ ...claim, ...bc.seedOwnedBcBill({ ...s, provider: physician.providerNo }, claim) }));
  for (const claim of claims) {
    sql.execute(`UPDATE billingmaster SET bill_amount=${h.sqlString(claim.stored)} WHERE billingmaster_no=${claim.billingmasterNo}`);
  }
  // Start PP with a registration suffix that disagrees with the newborn code. WC is valid.
  const newborn = claims.find(claim => claim.insurer === 'PP');
  for (const claim of claims.filter(row => row.insurer)) {
    sql.execute(`UPDATE billingmaster SET phn=?, dependent_num=?, oin_insurer_code=?, oin_registration_no=?,
      oin_birthdate=birth_date, oin_first_name='ALPHA', oin_surname='TEST', oin_sex_code='F',
      oin_address='1 TEST ST', oin_address3='TEST CITY', oin_address4='BC', oin_postalcode='V8V8V8'
      WHERE billingmaster_no=? AND demographic_no=?`,
    [BC_PHN, claim.suffix, claim.insurer, claim === newborn ? BC_PHN + '00' : BC_PHN, claim.billingmasterNo, patient]);
  }
  const comment = 'TELEPLAN P58 COMMENT';
  sql.execute('UPDATE billingmaster SET claim_comment=? WHERE billingmaster_no=?', [comment, claims[0].billingmasterNo]);
  const masters = claims.map(claim => claim.billingmasterNo).join(',');
  const before = recordTeleplanState(s, dir, masters);
  const counts = () => sql.value(`SELECT CONCAT_WS('|',
      (SELECT COUNT(*) FROM billactivity WHERE id > ${before.activity}),
      (SELECT COUNT(*) FROM log_teleplantx WHERE log_no > ${before.log}),
      (SELECT COUNT(*) FROM teleplan_submission_link WHERE id > ${before.link}),
      (SELECT GROUP_CONCAT(billingstatus ORDER BY billingmaster_no) FROM billingmaster WHERE billingmaster_no IN (${masters})),
      (SELECT GROUP_CONCAT(status ORDER BY billing_no) FROM billing WHERE demographic_no=${patient}))`);
  const untouched = '0|0|0|O,O,O,O|O,O,O,O';
  // The server makes a private staging folder here when it first opens the directory (#7207). What is in it counts: a refused batch
  // must leave nothing behind.
  const files = () => JSON.stringify(fs.readdirSync(dir, { recursive: true }).filter(name => name !== '.carlos-bc-teleplan').sort());
  const originalFiles = files();
  function assertUnchanged() {
    h.assert(counts() === untouched, 'A simulation or refused generation changed billing, batch, link or log rows');
    h.assert(before.sequenceRows() === before.sequenceJson, 'A simulation or refused generation advanced the sequence');
    h.assert(files() === originalFiles, 'A simulation or refused generation changed the Teleplan output directory');
  }
  h.assert(counts() === untouched, `The Teleplan fixtures did not start untouched: ${counts()}`);

  const { page: admin } = await ui.clickOpensPopupOrNavigates(s.schedule, s.schedule.locator('#admin-panel, #admin2').first(),
    { context: s.context, recorder: s.recorder, label: 'bc-teleplan-file-admin' });
  const menuLink = route => admin.locator(`a.xlink[rel$="${route}"]`).first();
  const contentFrame = async () => {
    const iframe = admin.locator('#dynamic-content iframe#myFrame');
    await iframe.waitFor({ timeout: TIMEOUT });
    const frame = await (await iframe.elementHandle()).contentFrame();
    h.assert(frame, 'The Teleplan page did not load into the Administration panel');
    return frame;
  };
  /** Open a menu item into the Administration panel; true when the item exists. */
  const openMenu = async (route, label) => {
    // The BC billing menu is there once Accounting Reports (shown on every BC install) is; only then
    // does a missing Teleplan item mean the install hides it.
    await menuLink('/billing/CA/BC/ViewBillingAccountReports').waitFor({ state: 'attached', timeout: TIMEOUT });
    const link = menuLink(route);
    if (await link.count() === 0) return null;
    await revealAuditLink(admin, link, 20000);
    // The accordion animates its height. Wait until the link is fully exposed before clicking.
    await admin.locator('#adminNav .collapsing').first().waitFor({ state: 'detached', timeout: TIMEOUT });
    const [response] = await Promise.all([
      admin.waitForResponse(r => new URL(r.url()).pathname.endsWith(route), { timeout: TIMEOUT }),
      link.click(),
    ]);
    h.assert(response.status() === 200, `${label} answered HTTP ${response.status()}`);
    const frame = await contentFrame();
    await frame.locator('select[name="providers"]').waitFor({ timeout: TIMEOUT });
    await h.assertNotErrorPage(frame, label);
    return frame;
  };
  /**
   * Pick the owned physician and press Create Report; waits for the iframe's own navigation. The
   * simulation form submits by GET (it has no method), the generation form by POST.
   */
  const createReport = async (frame, route, method, label) => {
    await frame.locator('select[name="providers"]').selectOption(physician.ohipNo);
    const navigated = admin.waitForEvent('framenavigated', { predicate: f => f === frame, timeout: TIMEOUT });
    navigated.catch(() => {});
    const [response] = await Promise.all([
      admin.waitForResponse(r => r.request().method() === method && new URL(r.url()).pathname.endsWith(route)
        && (method === 'POST' || new URL(r.url()).searchParams.get('providers') === physician.ohipNo), { timeout: TIMEOUT }),
      frame.locator('input[type="submit"][value="Create Report"]').click(),
    ]);
    h.assert(response.status() === 200, `${label} answered HTTP ${response.status()}`);
    await navigated;
    await frame.waitForLoadState('domcontentloaded');
    await h.assertNotErrorPage(frame, label);
  };
  // A claim's row links its invoice to the adjust page; the red rows under it are the report's validation
  // messages (the synthetic PHNs fail MSP's check digit), which link there too and are not claims.
  const claimLinks = frame => frame.locator('tr:not([bgcolor="red"]) > td > a[onclick*="reprocessBill?billingmaster_no="]');
  const claimLink = (frame, master) => frame.locator(
    `tr:not([bgcolor="red"]) > td > a[onclick*="billingmaster_no=${master.padStart(7, '0')}'"]`);

  await s.step(STEP.openSim, async () => {
    const frame = await openMenu(SIM_ROUTE, 'The Teleplan simulation');
    h.assert(frame, 'Administration is missing the Teleplan simulation');
    for (const route of ['/billing/CA/BC/ViewBillingTA', '/billing/CA/BC/ManageTeleplan']) {
      h.assert(await menuLink(route).count() === 1, `Administration is missing ${route}`);
    }
    for (const route of ['/billing/CA/BC/ViewBillingSim', '/billing/CA/BC/ViewBillingTeleplanGroupReport']) {
      h.assert(await menuLink(route).count() === 0, `Administration still offers ${route}`);
    }
    h.assert(await frame.locator(`select[name="providers"] option[value="${physician.ohipNo}"]`).count() === 1,
      'The simulation form does not list the owned billing physician');
  });

  await s.step(STEP.simulate, async () => {
    const frame = await contentFrame();
    const expectConflict = async (invalid, fault) => {
      const conflict = `Invoice ${invalid.billingNo} — ${fault}`;
      await createReport(frame, SIM_ROUTE, 'GET', 'The conflicting registration simulation');
      // The simulation puts the Local ID and the patient between the invoice and the fault.
      const [omittedInvoice, omittedFault] = [`Invoice ${invalid.billingNo} — Local ID ${invalid.billingmasterNo.padStart(7, '0')} — `,
        ` — not in the file: ${fault}`];
      const correction = frame.getByRole('link', { name: omittedInvoice }).filter({ hasText: omittedFault });
      h.assert(await correction.isVisible() &&
        (await correction.getAttribute('onclick')).includes(`reprocessBill?billingmaster_no=${invalid.billingmasterNo}'`),
        'The validation error does not link to the affected claim');
      for (const claim of claims) {
        h.assert(await claimLink(frame, claim.billingmasterNo).count() === (claim === invalid ? 0 : 1),
          'Only the conflicting claim should be omitted from the simulation');
      }
      h.assert(!(await frame.locator('body').innerText()).includes(OTHER_PHN), 'The simulation exposed a conflicting PHN');
      assertUnchanged();
      // Exercise the expected HTTP 400 without suppressing document errors in the browser recorder.
      const refused = await authenticatedProbe(s, new URL(GEN_ROUTE.slice(1), base).toString(), {
        method: 'POST', allowPost: true, mutatingPost: true, form: { providers: physician.ohipNo, Submit: 'Create Report' },
      });
      const message = await refused.text();
      h.assert(refused.status() === 400 && message.includes(conflict) && !message.includes(OTHER_PHN),
        `Generate must report the validation error with HTTP 400, got ${refused.status()}`);
      assertUnchanged();
    };
    const suffixConflict = 'Teleplan P102 conflicts with the dependent code';
    const phnConflict = 'Teleplan P102 conflicts with the claim PHN';
    await expectConflict(newborn, suffixConflict);

    // Reprocessing clears P102. The formatter must reconstruct it from the PHN and dependent code.
    sql.execute("UPDATE billingmaster SET oin_registration_no='' WHERE billingmaster_no=? AND demographic_no=?",
      [newborn.billingmasterNo, patient]);
    const wc = claims.find(claim => claim.insurer === 'WC');
    const setWcRegistration = value => sql.execute(
      'UPDATE billingmaster SET oin_registration_no=? WHERE billingmaster_no=? AND demographic_no=?',
      [value, wc.billingmasterNo, patient]);
    setWcRegistration(OTHER_PHN);
    await expectConflict(wc, phnConflict);
    setWcRegistration(BC_PHN);
    const icbc = claims.find(claim => !claim.insurer);
    const setIcbc = value => sql.execute(
      'UPDATE billingmaster SET icbc_claim_no=? WHERE billingmaster_no=? AND demographic_no=?',
      [value, icbc.billingmasterNo, patient]);
    setIcbc('LU005214');
    await expectConflict(icbc, 'Invalid ICBC claim number (P62). Check the number and check digit.');
    setIcbc('  '); // An unused P62 must occupy eight zeroes on the wire.
    await createReport(frame, SIM_ROUTE, 'GET', 'The corrected simulation');
    const total = frame.locator('tr').filter({ hasText: `Report total: ${claims.length} RECORDS PROCESSED` });
    h.assert(await total.isVisible() && (await total.innerText()).includes(`TOTAL: ${TOTAL}`),
      'The corrected simulation must total all four claims');
    h.assert(await frame.getByText('LOCAL ID', { exact: true }).isVisible(), 'The correction ID must not be labelled as the wire sequence');
    for (const conflict of [suffixConflict, phnConflict]) {
      h.assert(await frame.getByText(conflict).count() === 0, 'A stale P102 error survived correction');
    }
    for (const claim of claims) {
      const link = claimLink(frame, claim.billingmasterNo);
      h.assert(await link.count() === 1, `The simulation does not list claim ${claim.billingmasterNo} once`);
      const cells = link.locator('xpath=ancestor::tr[1]').locator('td');
      const healthNumber = claim.insurer ? BC_PHN + claim.suffix : phn;
      h.assert((await cells.nth(2).innerText()).trim() === healthNumber, 'The simulation shows the wrong health number');
      h.assert((await cells.nth(9).innerText()).trim() === claim.billingmasterNo.padStart(7, '0'), 'Incorrect local ID');
    }
    h.assert(await claimLinks(frame).count() === claims.length,
      `The simulation for the owned physician lists ${await claimLinks(frame).count()} claims, not ${claims.length}`);
    assertUnchanged();
  });

  let afterMenu;
  await s.step(STEP.openGen, async () => {
    const frame = await openMenu(GEN_ROUTE, 'The Teleplan file page');
    h.assert(frame, 'Administration ▸ Billing has no Teleplan file item');
    afterMenu = sql.value('SELECT IFNULL(MAX(id),0) FROM billactivity');
    h.assert(await frame.locator(`select[name="providers"] option[value="${physician.ohipNo}"]`).count() === 1,
      'The generation form does not list the owned billing physician');
  });

  let batch;
  await s.step(STEP.generate, async () => {
    const frame = await contentFrame();
    await createReport(frame, GEN_ROUTE, 'POST', 'Create Report (generate)');
    const rows = sql.rows(`SELECT id, ohipfilename, htmlfilename, claimrecord, total, status, creator FROM billactivity WHERE id > ${afterMenu}`);
    h.assert(rows.length === 1, `Create Report wrote ${rows.length} batches, not 1`);
    const [id, msp, html, records, total, status, creator] = rows[0];
    h.assert(creator === s.provider, 'The batch must identify the authenticated login');
    batch = { id, msp, html };
    h.assert(records === String(claims.length) && total === TOTAL && status === 'A',
      `The batch is ${records} claims, ${total}, status ${status}; not ${claims.length}, ${TOTAL}, A`);
    h.assert(BATCH_FILE.test(msp) && html === `${msp}.html`, `The batch names unexpected files: ${msp}, ${html}`);
    const file = path.join(dir, msp);
    h.assert(fs.existsSync(file) && fs.existsSync(path.join(dir, html)), 'The batch\'s MSP or HTML file is not in HOME_DIR');
    // The stored file ends in CR. Publishing adds the final LF. Compare by digest because SQL batch
    // output escapes the record separators.
    const bytes = fs.readFileSync(file);
    const body = bytes.length && bytes[bytes.length - 1] === 0x0a ? bytes.subarray(0, bytes.length - 1) : bytes;
    h.assert(createHash('sha256').update(body).digest('hex') === sql.value(`SELECT SHA2(ohipcontext, 256) FROM billactivity WHERE id=${id}`),
      'The MSP file on disk is not the batch\'s stored file');
    const onDisk = bytes.toString('latin1');
    h.assert(onDisk.endsWith('\r\n'), 'The final Teleplan record must end with CRLF');
    const lines = onDisk.split('\r\n').filter(Boolean);
    h.assert(lines[0].startsWith('VS1'), 'The MSP file does not start with its VS1 header');
    const records2 = lines.filter(line => line.startsWith('C02'));
    h.assert(records2.length === claims.length, `The MSP file has ${records2.length} C02 records, not ${claims.length}`);
    for (const claim of claims) {
      const record = records2.filter(line => c02(line).office === claim.billingmasterNo.padStart(7, '0'));
      h.assert(record.length === 1, `The MSP file has ${record.length} C02 records for claim ${claim.billingmasterNo}, not 1`);
      h.assert(record[0].length === 424, 'C02 must contain 424 characters');
      if (claim === claims[0]) h.assert(record[0].slice(147, 167) === comment, 'Missing P58 comment');
      h.assert(record[0].slice(168, 176) === '00000000', 'An unused P62 must contain eight zeroes');
      const fields = c02(record[0]);
      const expected = { payee: physician.ohipNo, practitioner: physician.ohipNo, phn: claim.insurer ? '0000000000' : phn, code: claim.code,
        amount: claim.wire };
      if (claim.insurer) {
        h.assert(record[0].slice(25, 41) === '0'.repeat(16), 'Other insurers require zero-filled P14–P18');
        h.assert(fields.insurer === claim.insurer && fields.registration === BC_PHN + claim.suffix, 'Incorrect P100 or P102');
      }
      for (const [field, value] of Object.entries(expected)) {
        h.assert(fields[field] === value, `Claim ${claim.billingmasterNo}'s C02 ${field} is ${JSON.stringify(fields[field])}, not ${value}`);
      }
    }
    h.assert(sql.value(`SELECT CONCAT_WS('|',
        (SELECT GROUP_CONCAT(billingstatus ORDER BY billingmaster_no) FROM billingmaster WHERE billingmaster_no IN (${masters})),
        (SELECT GROUP_CONCAT(status ORDER BY billing_no) FROM billing WHERE demographic_no=${patient}),
        (SELECT COUNT(*) FROM log_teleplantx WHERE billingmaster_no IN (${masters}) AND log_no > ${before.log}),
        (SELECT COUNT(DISTINCT billingmaster_no) FROM log_teleplantx WHERE billingmaster_no IN (${masters}) AND log_no > ${before.log}),
        (SELECT COUNT(*) FROM teleplan_submission_link WHERE bill_activity_id=${id} AND billingmaster_no IN (${masters})),
        (SELECT COUNT(DISTINCT billingmaster_no) FROM teleplan_submission_link WHERE bill_activity_id=${id} AND billingmaster_no IN (${masters})))`)
      === 'B,B,B,B|B,B,B,B|4|4|4|4', 'The claims are not each marked billed with one log line and one link to the batch');
    h.assert(before.sequenceRows() !== before.sequenceJson, 'Generate did not move the Teleplan sequence');
  });

  await s.step(STEP.activity, async () => {
    const frame = await contentFrame();
    const row = frame.locator('tbody tr').filter({ hasText: batch.msp });
    h.assert(await row.count() === 1, 'The Activity List does not list the new batch once');
    const records = (await row.locator('td').nth(3).innerText()).trim();
    h.assert(records === String(claims.length), `The Activity List row shows ${JSON.stringify(records)} claims, not ${claims.length}`);
    h.assert((await row.innerText()).includes(batch.html), 'The Activity List row does not name the batch\'s HTML file');
  });

  await s.step(STEP.simAgain, async () => {
    const frame = await openMenu(SIM_ROUTE, 'The Teleplan simulation');
    await createReport(frame, SIM_ROUTE, 'GET', 'The second simulation');
    h.assert(await claimLinks(frame).count() === 0,
      `The second simulation still lists ${await claimLinks(frame).count()} claims for the owned physician`);
  });

  await s.step(STEP.menuGet, async () => {
    const written = sql.value(`SELECT COUNT(*) FROM billactivity WHERE id > ${before.activity} AND id <= ${afterMenu}`);
    h.assert(written === '0', `Opening the Teleplan file item from the menu wrote ${written} batch(es)`);
    // The Activity List's year links reopen this page for that year; a GET naming a physician is refused.
    const frame = await openMenu(GEN_ROUTE, 'The Teleplan file page');
    const latest = sql.value('SELECT IFNULL(MAX(id),0) FROM billactivity');
    const year = frame.locator(`a[href*="${GEN_ROUTE}?year="]`).first();
    h.assert(await year.count() === 1, 'The Activity List has no year link back to the Teleplan file page');
    const yearResponse = await authenticatedProbe(s, new URL(await year.getAttribute('href'), frame.url()).toString(), { maxRedirects: 0 });
    h.assert(yearResponse.status() === 200, `A year link answered HTTP ${yearResponse.status()}`);
    const getWithPhysician = await authenticatedProbe(s,
      new URL(`${GEN_ROUTE.slice(1)}?providers=${encodeURIComponent(physician.ohipNo)}`, base).toString(), { maxRedirects: 0 });
    h.assert(getWithPhysician.status() === 405, `A GET naming the physician answered HTTP ${getWithPhysician.status()}, not 405`);
    const after = sql.value(`SELECT COUNT(*) FROM billactivity WHERE id > ${latest}`);
    h.assert(after === '0', `A year link or a GET naming the physician wrote ${after} batch(es)`);
  });

  await s.step(STEP.download, async () => {
    const frame = await openMenu(GEN_ROUTE, 'The Teleplan file page');
    // Exact text: the HTML file's name is the MSP file's name plus .html.
    const link = frame.locator('tbody tr').filter({ hasText: batch.msp }).locator('a')
      .filter({ hasText: new RegExp(`^\\s*${batch.msp}\\s*$`) });
    h.assert(await link.count() === 1, `The Activity List has ${await link.count()} links for the batch's MSP file, not 1`);
    const href = await link.getAttribute('href');
    const response = await s.context.request.get(new URL(href, frame.url()).toString(), { maxRedirects: 0 });
    h.assert(response.status() === 200, `The MSP file link answered HTTP ${response.status()}`);
    h.assert((await response.body()).toString('latin1').trim() === fs.readFileSync(path.join(dir, batch.msp), 'latin1').trim(),
      'The MSP file link did not return the file');
    // The files hold PHNs: each is a download, never a page rendered in CARLOS's origin.
    h.assert(/^attachment\b/i.test(response.headers()['content-disposition'] || '')
      && (response.headers()['content-type'] || '').startsWith('application/octet-stream'),
    `The MSP file link is not a download: ${response.headers()['content-type']}; ${response.headers()['content-disposition']}`);
    const html = await s.context.request.get(new URL(`billing/CA/BC/DownloadBilling?filename=${encodeURIComponent(batch.html)}`, base).toString(), { maxRedirects: 0 });
    h.assert(html.status() === 200 && /^attachment\b/i.test(html.headers()['content-disposition'] || ''),
      `The HTML report link answered HTTP ${html.status()} (${html.headers()['content-disposition']})`);
    // Only a file a batch names, and only by its name (a path is refused before the disk is read; no "../", which
    // the front door's WAF would block before CARLOS answered).
    for (const [name, status] of [[`${batch.msp}x`, 404], [`archive/${batch.msp}`, 400], ['carlos.properties', 404]]) {
      const refused = await s.context.request.get(new URL(`billing/CA/BC/DownloadBilling?filename=${encodeURIComponent(name)}`, base).toString(), { maxRedirects: 0 });
      h.assert(refused.status() === status, `DownloadBilling for ${JSON.stringify(name)} answered HTTP ${refused.status()}, not ${status}`);
    }
  });

  await s.step(STEP.labels, async () => {
    const generate = (await menuLink(GEN_ROUTE).innerText()).trim();
    const simulate = (await menuLink(SIM_ROUTE).innerText()).trim();
    h.assert(/generate/i.test(generate) && !/simulat/i.test(generate) && /simulat/i.test(simulate) && !/generate/i.test(simulate),
      `The item that generates is labelled "${generate}" and the one that simulates "${simulate}"`);
  });
  await admin.close();
}

if (require.main === module) runWorkflow('billing-bc-teleplan-file', workflow, { openMaster: false, preflight });
module.exports = { workflow, preflight, STEP, recordTeleplanState, BATCH_FILE };
