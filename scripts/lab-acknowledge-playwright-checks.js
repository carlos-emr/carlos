#!/usr/bin/env node
/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * Browser check for acknowledging a lab result — the step that records a
 * clinician has SEEN it.
 *
 * lab-macro-tickler covers raising a tickler from a lab macro; nothing drove the
 * acknowledge itself (`oscarMDS/UpdateStatus`), the lab's PDF, or the cumulative
 * values view. An acknowledge that stopped persisting leaves results looking
 * reviewed on screen and unreviewed in the record, with nothing failing anywhere.
 *
 * THE LAB IS OPENED THE WAY A PROVIDER OPENS IT: the Inbox link in the schedule's
 * top nav, then the result's own link in the Inboxhub list. That is the reason this
 * check is written this way rather than navigating to ViewLabDisplay directly — the
 * Inboxhub link carries providerNo, searchProviderNo, status and demoName that a
 * hand-built URL does not, and the acknowledge gate reads the provider context. A
 * direct URL exercises a shape no operator ever produces.
 *
 * labDisplay.jsp is also the reference implementation CLAUDE.md names for the CSRF
 * bootstrap rule: its acknowledge is a fetch() POST that reads the token from a
 * hidden input, so the token's presence is asserted explicitly. A page that renders
 * perfectly but bootstraps no token answers every acknowledge with a rejected
 * request and a console error the clinician never sees.
 *
 * Defaults are for the local devcontainer:
 *   npm run test:lab-acknowledge-playwright
 *
 * Optional environment:
 *   BASE_URL=http://127.0.0.1:8080/carlos
 *   CHROME_PATH=/path/to/chrome-or-chromium
 *   TEST_USER=carlosdoc TEST_PASSWORD=carlos2026 TEST_PIN=2026
 *   MYSQL_HOST=127.0.0.1 MYSQL_USER=root MYSQL_PASSWORD=password MYSQL_DATABASE=carlos
 *   LAB_PROVIDER_NO=999998        provider whose inbox is driven
 *   LAB_SEGMENT_ID=<hl7 lab_no>   lab to review; default: the lowest demo HL7 lab
 *                                 that is linked to a patient
 *   ALLOW_NON_LOCAL_BASE_URL=true only when intentionally targeting a non-local test app
 *
 * TWO REGRESSIONS THIS CHECK PINS, both found by an earlier version of it on
 * 2026.08.0-alpha12:
 *
 * - A lab acknowledge must not touch the DOCUMENT inbox queue. oscarMDSIndex.js
 *   updateStatus() used to call updateDocStatusInQueue(doclabid) for labs as well as
 *   documents, posting the lab segment id as `docid`; the server matched it against
 *   queue_document_link.document_id, and since lab and document ids are separate
 *   sequences, acknowledging lab 22 inactivated the queue link of document 22. The
 *   check plants a queue link whose document_id equals the lab's segment id and
 *   asserts it is still active after the acknowledge. (The window closing mid-fetch
 *   used to make this a race, visible as a console "Failed to fetch"; the console is
 *   asserted clean, so a reappearance fails here too.)
 * - The READ audit must name the lab the page rendered. With showLatest=true the
 *   page renders the newest version of the row's accession, and labDisplay.jsp used
 *   to write the audit row (and resolve the patient) from the REQUESTED id before
 *   making that substitution. The check reads the audit rows the open wrote and
 *   asserts each names the rendered segment.
 *
 * FIXTURE AND CLEANUP. The demo dataset routes every lab to provider 0, so no
 * provider has a reviewable inbox item. This check copies a demo lab into four owned
 * versions sharing a new accession (the messages, info rows, patient links and
 * provider-0 routing rows), routes the chain to the test provider, and acknowledges
 * the third delivery, which has the most final results. A later correction with
 * fewer final results must remain NEW. An older acknowledgement must keep its status, comment and timestamp;
 * the intervening NEW version must still be filed (#3879). Finally it removes the copies and every row
 * the review wrote for it (routing, the routing lock, the table_modification row the
 * application files when it deletes the provider-0 routing row), asserted by key.
 * It never acknowledges a demo lab: acknowledging one deleted the demo's provider-0
 * routing row for it (the application removes those on acknowledge) and nothing put it
 * back, so the demo lost a row on every run. LAB_SEGMENT_ID names the demo lab to copy and
 * must be LINKED to a patient: labDisplay refuses to acknowledge an unmatched lab, so an
 * unlinked fixture would make the check fail on the fixture rather than on the code.
 * Demo labs are opened only by the read-only showLatest probe, whose provider routing the
 * fixture restores exactly.
 */

const { chromium } = require('playwright');
const { shouldIgnoreHttpsErrors } = require('./lib/playwright-harness');
const { execFileSync } = require('child_process');
const fs = require('fs');
const os = require('os');
const path = require('path');
const {
  appUrl,
  assert,
  assertNoPageErrors,
  assertNotErrorPage,
  buildFailureDetails,
  createRecorder,
  getLaunchOptions,
  gotoApp,
  login,
  validateBaseUrl,
  validateMysqlHost,
  wirePage,
} = require('./eform-local-playwright-utils');

const config = {
  baseUrl: validateBaseUrl(process.env.BASE_URL || 'http://127.0.0.1:8080/carlos'),
  chromePath: process.env.CHROME_PATH || '',
  testUser: process.env.TEST_USER || 'carlosdoc',
  testPassword: process.env.TEST_PASSWORD || 'carlos2026',
  testPin: process.env.TEST_PIN || '2026',
};
const mysqlHost = validateMysqlHost(process.env.MYSQL_HOST || '127.0.0.1');
const mysqlUser = process.env.MYSQL_USER || 'root';
const mysqlPassword = process.env.MYSQL_PASSWORD || 'password';
const mysqlDatabase = process.env.MYSQL_DATABASE || 'carlos';
const providerNo = process.env.LAB_PROVIDER_NO || '999998';
assert(/^\d+$/.test(providerNo), 'LAB_PROVIDER_NO must be numeric');

const {createLabRoutingFixture} = require('./lib/lab-routing-fixture');
const { LOCK_NOT_SHARED } = require('./lab-forwarding-rules-playwright-checks');
const { createOwnedLab } = require('./lib/owned-lab');

const ackComment = `PW_LABACK_${Date.now()}`;
const recorder = createRecorder();
const passed = [];

// Captured so cleanup can put the deployment back exactly as it was.
// segmentId is the OWNED copy of a demo lab (see cloneLab); only it is ever acknowledged.
let segmentId = null;
let demographicNo = null;
let routingFixture = null;
// The planted queue_document_link row (see the header): created when no document
// shares the lab's number, otherwise the existing link's status is remembered.
let queueLinkCreatedByCheck = false;
let originalQueueLinkStatus = null;
// The single queue_document_link row the fixture touched, by primary key: a document
// can be linked to several queues, and restoring by document_id would overwrite the
// rows this check never changed.
let queueLinkRowId = null;
// The second, read-only fixture has a newer version. Its Inbox row must still open
// the selected segment; an explicit showLatest request is tested separately.
let showLatestProbe = null;
let showLatestRoutingFixture = null;

let mysqlDefaults = null;
// A MySQL option file interprets backslash escapes, so a password containing \ or "
// reaches the client mangled unless it is quoted and escaped here.
function encodeOptionFileValue(value) {
  return `"${value.replace(/\\/g, '\\\\').replace(/"/g, '\\"')}"`;
}

function initMysqlDefaults() {
  if (/[\r\n]/.test(mysqlPassword)) {
    throw new Error('MYSQL_PASSWORD must not contain newline characters');
  }
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'lab-ack-'));
  // A throw between mkdtemp and the assignment below would leave the directory --
  // and possibly a written password file -- with nothing tracking it for cleanup.
  try {
    const file = path.join(dir, 'mysql-defaults.cnf');
    fs.writeFileSync(file, `[client]\npassword=${encodeOptionFileValue(mysqlPassword)}\n`, { mode: 0o600 });
    mysqlDefaults = { dir, file };
  } catch (error) {
    fs.rmSync(dir, { recursive: true, force: true });
    throw error;
  }
}
function cleanupMysqlDefaults() {
  if (mysqlDefaults) {
    fs.rmSync(mysqlDefaults.dir, { recursive: true, force: true });
    mysqlDefaults = null;
  }
}
function sql(query) {
  assert(mysqlDefaults, 'MySQL defaults file has not been initialized');
  return execFileSync('mysql', [
    `--defaults-extra-file=${mysqlDefaults.file}`,
    '-h', mysqlHost, '-u', mysqlUser, mysqlDatabase, '-N', '-B', '-e', query,
  ], { encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'], timeout: 15000 }).trim();
}
function sqlRows(query) {
  const out = sql(query);
  return out ? out.split('\n').map((line) => line.split('\t')) : [];
}
function escapeSql(value) {
  return String(value).replace(/\\/g, '\\\\').replace(/'/g, "''");
}

function pass(message) {
  passed.push(message);
  console.log(`PASS ${message}`);
}

async function waitFor(probe, description, timeoutMs = 30000) {
  const deadline = Date.now() + timeoutMs;
  let last;
  while (Date.now() < deadline) {
    last = await probe();
    if (last) {
      return last;
    }
    await new Promise((resolve) => setTimeout(resolve, 250));
  }
  throw new Error(`timed out waiting for ${description}; last value=${JSON.stringify(last)}`);
}

/**
 * Returns the segment labDisplay will render for this lab under showLatest=true.
 *
 * Legacy callers may request showLatest=true, and on that flag labDisplay.jsp
 * REPLACES the requested segment with the last element of
 * Hl7textResultsData.getMatchingLabs(): the labs sharing its non-empty accession
 * number whose OBR date lies within four months of the requested lab's, in the
 * order Hl7TextInfoDao.findByLabIdViaMagic returns them -- final_result_count,
 * obr_date, lab_no. That is NOT "the highest lab_no": a re-issued result with a
 * lower number can sort last. This mirrors that selection so the fixture routed
 * to the provider is the segment the page will actually render; if the two ever
 * disagreed, the check would fail on fixture selection instead of on the
 * acknowledge it exists to exercise. CLS-type labs use a different matcher
 * (filler order number) and are excluded from the default fixture search.
 */
function matchingSegmentsFor(labNo) {
  const matches = sqlRows(
    'SELECT a.lab_no FROM hl7TextInfo a JOIN hl7TextInfo b ON a.accessionNum = b.accessionNum'
    + ` WHERE b.lab_no=${Number(labNo)} AND a.accessionNum <> ''`
    + " AND a.obr_date IS NOT NULL AND b.obr_date IS NOT NULL"
    + " AND ABS(TIMESTAMPDIFF(MONTH, STR_TO_DATE(a.obr_date, '%Y-%m-%d %H:%i:%s'), STR_TO_DATE(b.obr_date, '%Y-%m-%d %H:%i:%s'))) < 4"
    + ' ORDER BY a.final_result_count, a.obr_date, a.lab_no'
  ).map(row => row[0]);
  return matches.length ? matches : [String(labNo)];
}

function renderedSegmentFor(labNo) {
  return matchingSegmentsFor(labNo).at(-1);
}

function resolveSegment() {
  if (process.env.LAB_SEGMENT_ID) {
    const requested = process.env.LAB_SEGMENT_ID;
    assert(/^\d+$/.test(requested), 'LAB_SEGMENT_ID must be numeric');
    const linked = sql(
      `SELECT demographic_no FROM patientLabRouting WHERE lab_no=${Number(requested)} AND lab_type='HL7' LIMIT 1`
    );
    assert(linked, `LAB_SEGMENT_ID=${requested} is not an HL7 lab linked to a patient`);
    const rendered = renderedSegmentFor(requested);
    assert(rendered === requested,
      `LAB_SEGMENT_ID=${requested} is not the latest version (${rendered});`
      + ' this fixture requires a template that renders as itself');
    return { segmentId: requested, demographicNo: linked };
  }
  // Identical copies are separate deliveries on generic feeds. CML requires revision
  // evidence and ExcellerisON treats identical copies as retransmissions.
  const candidates = sqlRows(
    'SELECT h.lab_no, pl.demographic_no FROM hl7TextInfo h'
    + " JOIN patientLabRouting pl ON pl.lab_no=h.lab_no AND pl.lab_type='HL7'"
    + " JOIN hl7TextMessage m ON m.lab_id=h.lab_no AND m.type NOT IN ('','CLS','CML','ExcellerisON')"
    + ' ORDER BY h.lab_no'
  );
  const row = candidates.find(([labNo]) => renderedSegmentFor(labNo) === labNo);
  assert(row, 'the deployment has no generic delivery-ordered HL7 lab linked to a patient that is its own rendered segment; set LAB_SEGMENT_ID');
  return { segmentId: row[0], demographicNo: row[1] };
}

// The owned copy of a demo lab (lib/owned-lab.js): cloneLab() makes it and returns its number, removeOwnedLab() removes it and
// every row the review wrote for it, by its own keys, and asserts it gone.
const { cloneLab, removeOwnedLab } = createOwnedLab({ sql, sqlRows, lockNotShared: LOCK_NOT_SHARED });
const otherOwnedLabs = [];
let laterCorrection;
let olderVersions = [];
let olderAcknowledgement = null;

/** Own every version so the regression never changes a demo report's review history. */
function seedReviewVersions(template) {
  function otherDelivery() {
    const owned = createOwnedLab({ sql, sqlRows, lockNotShared: LOCK_NOT_SHARED });
    otherOwnedLabs.push(owned);
    return owned.cloneLab(template);
  }
  // Generic sources use delivery order for review. Display order still uses final counts.
  olderVersions = [otherDelivery(), otherDelivery()];
  segmentId = cloneLab(template);
  laterCorrection = otherDelivery();
  const accession = sql(`SELECT accessionNum FROM hl7TextInfo WHERE lab_no=${Number(segmentId)}`);
  [...olderVersions, segmentId, laterCorrection].forEach((id, index) => {
    const count = id === laterCorrection ? 1 : index;
    sql(`UPDATE hl7TextInfo SET accessionNum='${escapeSql(accession)}', final_result_count=${count}
      WHERE lab_no=${Number(id)}`);
  });
}

function earlierReviewSnapshot() {
  return sqlRows(`SELECT id, status, HEX(comment), HEX(timestamp) FROM providerLabRouting
    WHERE provider_no='${escapeSql(providerNo)}' AND lab_type='HL7'
    AND lab_no=${Number(olderVersions[0])} ORDER BY id`);
}

function seedEarlierAcknowledgement() {
  sql(`UPDATE providerLabRouting SET status='A', comment='Earlier review [literal] $1',
    timestamp='2009-02-13 23:31:30' WHERE provider_no='${escapeSql(providerNo)}'
    AND lab_type='HL7' AND lab_no=${Number(olderVersions[0])}`);
  olderAcknowledgement = earlierReviewSnapshot();
  assert(olderAcknowledgement.length > 0 && olderAcknowledgement.every(row => row[1] === 'A'),
    'the older acknowledged version was not seeded');
}

function routingRow() {
  const row = sqlRows(
    `SELECT id, status FROM providerLabRouting WHERE provider_no='${escapeSql(providerNo)}'`
    + ` AND lab_no=${Number(segmentId)} AND lab_type='HL7' LIMIT 1`
  )[0];
  return row ? { id: row[0], status: row[1] } : null;
}

/** Routes the chosen lab to the test provider as unreviewed, remembering what was there. */
function seedRouting() {
  const source = sql(`SELECT type FROM hl7TextMessage WHERE lab_id=${Number(segmentId)}`);
  assert(source && !['CLS', 'CML', 'ExcellerisON'].includes(source),
    'the acknowledgement fixture requires a generic delivery-ordered source');
  const chain = matchingSegmentsFor(segmentId);
  assert(chain.length === 4 && chain.at(-1) === String(segmentId),
    'the four owned versions must display the reviewed lab last');
  routingFixture = createLabRoutingFixture(sql, sqlRows, providerNo, chain);
  routingFixture.prepare();
}

function queueLinkRow() {
  const row = sqlRows(
    `SELECT id, status FROM queue_document_link WHERE document_id=${Number(segmentId)} ORDER BY id LIMIT 1`
  )[0];
  return row ? { id: row[0], status: row[1] } : null;
}

/**
 * Plants the document queue link a lab acknowledge must leave alone. queue_id 1 is
 * the seeded default queue; the link is only ever read back by id, so it does not
 * matter to the check whether a document with that number exists.
 */
function seedQueueLink() {
  const existing = queueLinkRow();
  if (existing) {
    queueLinkRowId = existing.id;
    originalQueueLinkStatus = existing.status;
    sql(`UPDATE queue_document_link SET status='A' WHERE id=${Number(existing.id)}`);
    return;
  }
  sql(`INSERT INTO queue_document_link (queue_id, document_id, status) VALUES (1, ${Number(segmentId)}, 'A')`);
  // Separate mysql invocations are separate sessions, so LAST_INSERT_ID() is not
  // available here; the row just written is the newest one for this document.
  queueLinkRowId = sql(
    `SELECT id FROM queue_document_link WHERE queue_id=1 AND document_id=${Number(segmentId)} ORDER BY id DESC LIMIT 1`
  );
  queueLinkCreatedByCheck = true;
}

function cleanupQueueLink() {
  if (segmentId === null || queueLinkRowId === null || !/^\d+$/.test(queueLinkRowId)) {
    return;
  }
  if (queueLinkCreatedByCheck) {
    sql(`DELETE FROM queue_document_link WHERE id=${Number(queueLinkRowId)}`);
  } else if (originalQueueLinkStatus !== null) {
    // mysql -N -B prints a NULL status as the text NULL; put a real NULL back.
    const restored = originalQueueLinkStatus === 'NULL' ? 'NULL' : `'${escapeSql(originalQueueLinkStatus)}'`;
    sql(`UPDATE queue_document_link SET status=${restored} WHERE id=${Number(queueLinkRowId)}`);
  }
}

/**
 * Finds a routed-but-superseded lab, if the deployment has one.
 *
 * Opens that exact report from the Inbox, then explicitly requests showLatest to
 * verify that the viewer's received date follows the rendered version. This probe
 * is read-only -- it never acknowledges.
 * Returns null when no accession on this deployment has two versions with different
 * received dates, in which case there is nothing to assert.
 */
function findShowLatestProbe() {
  const rows = sqlRows(
    'SELECT h.lab_no, m.created FROM hl7TextInfo h'
    + " JOIN patientLabRouting pl ON pl.lab_no=h.lab_no AND pl.lab_type='HL7'"
    + " JOIN hl7TextMessage m ON m.lab_id=h.lab_no AND IFNULL(m.type,'') <> 'CLS'"
    + " WHERE h.accessionNum <> '' ORDER BY h.lab_no"
  );
  for (const [labNo, created] of rows) {
    const rendered = renderedSegmentFor(labNo);
    if (rendered === labNo) {
      continue;
    }
    const renderedCreated = sql(`SELECT created FROM hl7TextMessage WHERE lab_id=${Number(rendered)}`);
    if (!renderedCreated || renderedCreated === created) {
      continue;
    }
    return {
      requested: labNo,
      rendered,
      requestedDate: formatReceived(created),
      renderedDate: formatReceived(renderedCreated),
    };
  }
  return null;
}

/** The "yyyy-MM-dd HH:mm" the lab header renders, from a MySQL DATETIME. */
function formatReceived(value) {
  return value.replace('T', ' ').slice(0, 16);
}

function seedShowLatestRouting(probe) {
  showLatestRoutingFixture = createLabRoutingFixture(sql, sqlRows, providerNo, [probe.requested]);
  showLatestRoutingFixture.prepare(false);
}

function cleanupFixture() {
  const failures = [];
  for (const cleanup of [() => showLatestRoutingFixture?.cleanup(), cleanupQueueLink,
    () => routingFixture?.cleanup(), removeOwnedLab, ...otherOwnedLabs.map(owned => () => owned.removeOwnedLab())]) {
    try { cleanup(); } catch (error) { failures.push(error); }
  }
  if (failures.length) throw new AggregateError(failures, 'Lab acknowledgement fixture cleanup failed');
}

/**
 * Opens the Inboxhub from the Inbox link in the schedule's top nav.
 *
 * scheduleNav=1 is what makes that link a real href rather than "#": without it
 * the schedule renders the Inbox tab inert and expects a popup helper instead.
 */
async function openInboxhubFromSchedule(context) {
  const page = await context.newPage();
  wirePage(page, 'schedule', recorder);
  await gotoApp(page, config.baseUrl,
    '/provider/providercontrol?displaymode=day&dboperation=searchappointmentday&viewall=1&scheduleNav=1');
  await page.waitForLoadState('networkidle', { timeout: 45000 }).catch(() => {});
  await assertNotErrorPage(page, 'schedule day sheet');

  const inboxLink = page.locator('a#inboxLink').first();
  assert(await inboxLink.count() > 0, 'the schedule top nav rendered no Inbox link');
  await Promise.all([
    page.waitForLoadState('domcontentloaded', { timeout: 45000 }),
    inboxLink.click(),
  ]);
  await page.waitForLoadState('networkidle', { timeout: 45000 }).catch(() => {});
  await assertNotErrorPage(page, 'Inboxhub');
  assert(/\/web\/inboxhub\/Inboxhub/.test(page.url()),
    `the schedule Inbox link landed on ${page.url()} instead of the Inboxhub`);
  return page;
}

/**
 * Opens the lab by clicking its row in the Inboxhub list.
 *
 * The row's link carries providerNo/searchProviderNo/status/demoName that a
 * hand-built ViewLabDisplay URL would omit, which is exactly why the lab is
 * reached this way.
 */
async function openLabFromInboxhub(context, inboxhub) {
  const row = inboxhub.locator(`tr[data-segment-id="${segmentId}"][data-lab-type="HL7"]`).first();
  await row.waitFor({ state: 'attached', timeout: 30000 });
  const labLink = row.locator('a[data-on-click="inboxhub.open-report"], a[onclick*="reportWindow"]').first();
  assert(await labLink.count() > 0, `the Inboxhub row for lab ${segmentId} rendered no result link`);

  const popupPromise = context.waitForEvent('page', { timeout: 45000 });
  await labLink.click();
  const popup = await popupPromise;
  wirePage(popup, 'lab-display', recorder, async (dialog, entry) => {
    // The acknowledge raises a comment prompt and, on some deployments, a
    // confirm. Both are accepted here; the prompt is answered with this run's
    // marker so cleanup can withdraw exactly the review this check wrote.
    recorder.dialogs.push({ ...entry, accepted: true });
    await dialog.accept(dialog.type() === 'prompt' ? ackComment : undefined).catch(() => {});
  });
  await popup.waitForLoadState('domcontentloaded', { timeout: 45000 });
  await popup.waitForLoadState('networkidle', { timeout: 45000 }).catch(() => {});
  await assertNotErrorPage(popup, 'lab display');

  const token = await popup.evaluate(() => {
    const input = document.querySelector('input[name="CSRF-TOKEN"]');
    return input ? input.value : null;
  });
  assert(token,
    'the lab display bootstrapped no CSRF-TOKEN input; its acknowledge fetch would be rejected');
  // The form id carries the segment the page actually resolved to. Asserting it
  // matches the routed one pins report identity from the operator's side:
  // the Inboxhub row promises a lab, and the page it opens must be that lab.
  const renderedSegments = await popup.locator('form[id^="acknowledgeForm_"]')
    .evaluateAll((forms) => forms.map((form) => form.id.replace('acknowledgeForm_', '')));
  assert(renderedSegments.length > 0,
    `the lab display rendered no acknowledge form at all (segment ${segmentId})`);
  assert(renderedSegments.includes(segmentId),
    `the Inboxhub row for lab ${segmentId} opened a page whose acknowledge form(s) are for`
    + ` ${JSON.stringify(renderedSegments)}; showLatest resolved off the routed segment, so an`
    + ' acknowledge here would be recorded against a lab the provider never had in their inbox');
  return { popup, token };
}

/**
 * Opens the superseded lab from its own Inboxhub row, read-only.
 *
 * Same path as the acknowledge open: the row's link must preserve its identity.
 */
async function openSupersededLabFromInboxhub(context) {
  const inboxhub = await openInboxhubFromSchedule(context);
  const row = inboxhub.locator(`tr[data-segment-id="${showLatestProbe.requested}"][data-lab-type="HL7"]`).first();
  await row.waitFor({ state: 'attached', timeout: 30000 });
  const labLink = row.locator('a[data-on-click="inboxhub.open-report"], a[onclick*="reportWindow"]').first();
  assert(await labLink.count() > 0,
    `the Inboxhub row for superseded lab ${showLatestProbe.requested} rendered no result link`);

  const popupPromise = context.waitForEvent('page', { timeout: 45000 });
  await labLink.click();
  const popup = await popupPromise;
  wirePage(popup, 'lab-display-superseded', recorder);
  await popup.waitForLoadState('domcontentloaded', { timeout: 45000 });
  await popup.waitForLoadState('networkidle', { timeout: 45000 }).catch(() => {});
  await assertNotErrorPage(popup, 'superseded lab display');

  const renderedSegments = await popup.locator('form[id^="acknowledgeForm_"]')
    .evaluateAll((forms) => forms.map((form) => form.id.replace('acknowledgeForm_', '')));
  assert(renderedSegments.length === 1 && renderedSegments[0] === showLatestProbe.requested,
    `the Inboxhub row for lab ${showLatestProbe.requested} silently opened another report:`
    + ` ${JSON.stringify(renderedSegments)}`);
  assert((await popup.locator('body').innerText()).includes(showLatestProbe.requestedDate),
    'The selected historical report does not carry its own received date');
  pass('an older Inbox report opens that exact version and received date');
  await inboxhub.close().catch(() => {});
  return popup;
}

/**
 * Fetches the lab's PDF and inspects the bytes.
 *
 * PrintPDF is a direct-response route, and CLAUDE.md's rule for those exists
 * because the failure mode is an HTML error page delivered with a PDF content
 * type. A navigation would hand that to the browser's viewer and the check could
 * not tell the difference.
 */
async function checkLabPdf(popup, token) {
  const url = appUrl(config.baseUrl, `/lab/CA/ALL/PrintPDF?segmentID=${encodeURIComponent(segmentId)}`);
  const result = await popup.evaluate(async ({ target, csrfToken, segment }) => { // nosemgrep: javascript.playwright.security.audit.playwright-evaluate-arg-injection.playwright-evaluate-arg-injection -- all values are passed as Playwright arguments, not interpolated into code: target is built by appUrl from the loopback-restricted validateBaseUrl result, csrfToken is read from the app's own hidden CSRF-TOKEN input on this page, and segment is a digits-validated lab id (LAB_SEGMENT_ID regex or the database's own lab_no)
    const response = await fetch(target, {
      method: 'POST',
      credentials: 'same-origin',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded', 'CSRF-TOKEN': csrfToken || '' },
      body: `segmentID=${encodeURIComponent(segment)}&CSRF-TOKEN=${encodeURIComponent(csrfToken || '')}`,
    });
    const buffer = await response.arrayBuffer();
    const head = new Uint8Array(buffer.slice(0, 5));
    return {
      status: response.status,
      contentType: response.headers.get('content-type') || '',
      length: buffer.byteLength,
      head: Array.from(head).map((b) => String.fromCharCode(b)).join(''),
    };
  }, { target: url, csrfToken: token, segment: segmentId });

  assert(result.status === 200, `lab PrintPDF returned HTTP ${result.status}`);
  assert(result.head.startsWith('%PDF'),
    `lab PrintPDF did not return PDF bytes: contentType=${result.contentType} head=${JSON.stringify(result.head)}`);
  return result;
}

/**
 * Acknowledges the lab through the page's own Acknowledge control.
 *
 * The POST is the signal, not a dialog: the "are you sure" confirm is conditional
 * (a clinic preference suppresses it, and on a default install confirmAck()
 * returns true without prompting), so waiting for a dialog that will not come is
 * how this check used to hang.
 */
async function acknowledgeLab(popup) {
  const ackControl = popup.locator('input[onclick*="ackLab"], button[onclick*="ackLab"]').first();
  assert(await ackControl.count() > 0, 'the lab display rendered no Acknowledge control');

  const [response] = await Promise.all([
    popup.waitForResponse((r) => r.request().method() === 'POST'
      && /\/oscarMDS\/UpdateStatus$/.test(new URL(r.url()).pathname), { timeout: 45000 }),
    ackControl.click(),
  ]);
  assert(response.status() < 400, `oscarMDS/UpdateStatus returned HTTP ${response.status()}`);

  return waitFor(() => {
    const row = routingRow();
    return row && row.status === 'A' ? row : null;
  }, `lab ${segmentId} routing status to become A (acknowledged)`);
}

async function checkCumulativeValues(context) {
  const page = await context.newPage();
  wirePage(page, 'cumulative-labs', recorder);
  try {
    const names = sqlRows(`SELECT last_name,first_name FROM demographic WHERE demographic_no=${Number(demographicNo)}`);
    assert(names.length === 1 && names[0].length === 2 && names[0].every(name => name.trim()),
      'cumulative lab fixture must resolve one patient with a complete name');
    const response = await gotoApp(page, config.baseUrl,
      `/lab/ViewCumulativeLabValues?demographic_no=${encodeURIComponent(demographicNo)}`);
    assert(response.status() < 400, `ViewCumulativeLabValues returned HTTP ${response.status()}`);
    await page.waitForLoadState('networkidle', { timeout: 45000 }).catch(() => {});
    await assertNotErrorPage(page, 'cumulative lab values');
    // A generic cumulative-labs shell also renders for a missing patient parameter.
    // Require the actual tag's patient header, rather than accepting that shell as patient data.
    const normalize = text => text.trim().replace(/\s+/g, ' ');
    const expectedName = normalize(`${names[0][0]}, ${names[0][1]}`);
    const header = normalize(await page.locator('.TopStatusBar td').first().innerText());
    assert(header.startsWith(expectedName + ' '),
      'cumulative lab values must show the selected patient in the rendered header');
    return await page.locator('body').innerText();
  } finally {
    await page.close().catch(() => {});
  }
}

require('./lib/legacy-check').runLegacyCheck('lab-acknowledge',async({cancellation})=>{
  initMysqlDefaults();
  let browser = null;
  let context = null;
  // Setup runs inside the try so a failure before the browser opens still reaches the
  // finally: initMysqlDefaults has already written a 0600 file holding the database
  // password, and a throw here used to leave it on disk for the life of the host.
  try {
    const resolved = resolveSegment();
    demographicNo = resolved.demographicNo;
    // Only owned copies are routed and reviewed; the demonstration report remains a template.
    seedReviewVersions(resolved.segmentId);
    seedRouting();
    seedEarlierAcknowledgement();
    seedQueueLink();

    browser = await chromium.launch({...getLaunchOptions(config.chromePath),...require('./lib/playwright-harness').NO_PLAYWRIGHT_SIGNAL_HANDLING});
    context = await browser.newContext({ ignoreHTTPSErrors: shouldIgnoreHttpsErrors() });

    await login(context, config, recorder);

    cancellation.throwIfCancelled();
    const inboxhub = await openInboxhubFromSchedule(context);
    pass(`the schedule Inbox link opens the Inboxhub for provider ${providerNo}`);

    const auditHighWater = sql('SELECT IFNULL(MAX(id), 0) FROM log');
    const { popup, token } = await openLabFromInboxhub(context, inboxhub);
    pass(`the Inboxhub row opens lab ${segmentId} with an acknowledge form and a bootstrapped CSRF token`);

    // Every READ audit row the open wrote must name the segment the page rendered,
    // not the one the row's URL asked for (see the header).
    const auditedSegments = sqlRows(
      `SELECT contentId FROM log WHERE id > ${Number(auditHighWater)} AND provider_no='${escapeSql(providerNo)}'`
      + " AND content='lab' AND action='read' ORDER BY id"
    ).map((row) => row[0]);
    assert(auditedSegments.length > 0, 'opening the lab wrote no READ audit row');
    assert(auditedSegments.every((id) => id === segmentId),
      `the READ audit named lab(s) ${JSON.stringify(auditedSegments)} but the page rendered lab ${segmentId}`);
    pass(`the READ audit names the rendered lab ${segmentId}`);

    cancellation.throwIfCancelled();
    const pdf = await checkLabPdf(popup, token);
    pass(`the lab PDF print returns ${pdf.length} real PDF bytes`);

    cancellation.throwIfCancelled();
    const acknowledged = await acknowledgeLab(popup);
    pass(`acknowledging lab ${segmentId} persisted routing status ${acknowledged.status}`);
    assert(JSON.stringify(earlierReviewSnapshot()) === JSON.stringify(olderAcknowledgement),
      'acknowledging a newer version changed the older acknowledgement status, comment or timestamp');
    assert(sql(`SELECT status FROM providerLabRouting WHERE provider_no='${escapeSql(providerNo)}'
      AND lab_type='HL7' AND lab_no=${Number(olderVersions[1])}`) === 'F',
    'the unreviewed version after the older acknowledgement was not filed');
    assert(sql(`SELECT status FROM providerLabRouting WHERE provider_no='${escapeSql(providerNo)}'
      AND lab_type='HL7' AND lab_no=${Number(laterCorrection)}`) === 'N',
    'reviewing the preceding report filed a later correction with fewer final results');
    pass('the older acknowledgement is unchanged, the intervening report is filed and the later correction remains new');

    const unreviewed = sql(
      `SELECT COUNT(*) FROM providerLabRouting WHERE provider_no='${escapeSql(providerNo)}'`
      + ` AND lab_no=${Number(segmentId)} AND lab_type='HL7' AND status='N'`
    );
    assert(unreviewed === '0',
      `lab ${segmentId} is still queued as unreviewed for provider ${providerNo} after acknowledgement`);
    pass('the acknowledged lab no longer sits in the provider unreviewed queue');

    const queueLink = queueLinkRowId !== null
      ? (() => { const st = sql(`SELECT status FROM queue_document_link WHERE id=${Number(queueLinkRowId)}`); return st ? { id: queueLinkRowId, status: st } : null; })()
      : queueLinkRow();
    assert(queueLink && queueLink.status === 'A',
      `acknowledging lab ${segmentId} changed the DOCUMENT queue link for document_id ${segmentId}`
      + ` to ${JSON.stringify(queueLink)}; a lab acknowledge must not reach the document queue`);
    pass(`the document queue link sharing number ${segmentId} is untouched by the lab acknowledge`);

    // The header's Date Received belongs to the segment the page RENDERED. Before this
    // branch it was read from the requested id, so an Inboxhub row could open the newest
    // version of an accession under an older version's received date.
    showLatestProbe = findShowLatestProbe();
    if (showLatestProbe) {
      seedShowLatestRouting(showLatestProbe);
      const probePage = await openSupersededLabFromInboxhub(context);
      // Legacy callers can still explicitly request the latest version. Keep the
      // date/audit substitution regression covered separately from row identity.
      const latestUrl = new URL(probePage.url());
      latestUrl.searchParams.set('showLatest', 'true');
      await gotoApp(probePage, config.baseUrl, latestUrl.pathname.slice(new URL(config.baseUrl).pathname.length)
        + latestUrl.search);
      await assertNotErrorPage(probePage, 'explicit latest lab display');
      assert(await probePage.locator(`#acknowledgeForm_${showLatestProbe.rendered}`).count() === 1,
        'An explicit latest-version request did not open the expected report');
      const probeText = await probePage.locator('body').innerText();
      assert(probeText.includes(showLatestProbe.renderedDate),
        `the lab display rendered segment ${showLatestProbe.rendered} but its header does not carry`
        + ` that segment's received date ${showLatestProbe.renderedDate}`);
      assert(!probeText.includes(showLatestProbe.requestedDate),
        `the lab display rendered segment ${showLatestProbe.rendered} while showing the REQUESTED`
        + ` segment ${showLatestProbe.requested}'s received date ${showLatestProbe.requestedDate};`
        + ' the received date is being read before showLatest settles which segment the page shows');
      await probePage.close().catch(() => {});
      pass(`the header of a superseded lab (${showLatestProbe.requested} -> ${showLatestProbe.rendered})`
        + ' carries the rendered version\'s received date');
    } else {
      console.log('WARN no accession on this deployment has two versions with different received'
        + ' dates; the showLatest received-date assertion had nothing to run against');
    }

    cancellation.throwIfCancelled();
    const cumulative = await checkCumulativeValues(context);
    assert(cumulative.length > 0, 'the cumulative lab values page rendered nothing');
    pass(`cumulative lab values render for demographic ${demographicNo}`);

    assertNoPageErrors(recorder);
    assert(recorder.badResponses.length === 0,
      `unexpected HTTP errors: ${JSON.stringify(recorder.badResponses, null, 2)}`);
    assert(recorder.consoleIssues.length === 0,
      `unexpected console issues: ${JSON.stringify(recorder.consoleIssues, null, 2)}`);
    console.log(`\nPASS lab acknowledge: ${passed.length} checks, 0 failures`);
  } catch (error) {
    console.error(`FAIL lab acknowledge: ${error.stack || error.message}`);
    console.error(JSON.stringify(buildFailureDetails(recorder), null, 2));
    process.exitCode = 1;
  } finally {
    if (context) await context.close().catch(() => {});
    if (browser) await browser.close().catch(() => {});
    try {
      cleanupFixture();
    } finally {
      cleanupMysqlDefaults();
    }
  }
});
