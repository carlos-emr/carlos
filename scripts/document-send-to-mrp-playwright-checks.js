#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * Send to MRP from a document's page.
 *
 * WHY THIS CHECK EXISTS. The "Send to MRP" box on a document's page puts the document in the
 * patient's most responsible provider's Inbox. It used to route to whatever provider number the
 * patient record held. A record with no MRP, or with a number that names no provider (imported or
 * typed data), got a routing row that nobody's Inbox reads, and the page reported success: the
 * clinician believed the document was delivered. The action now refuses both with HTTP 409 before
 * anything is routed, and the page shows its "Failed to send MRP" marker (#6990). No other check
 * pressed the box.
 *
 * User path (as the shared test login): the document's page (documentManager/ViewMultiPageDocDisplay,
 * which the Inbox's document links and the incoming-document queue open) > Demographic row >
 * "Send to MRP" > the "Send to Most Responsible Provider?" confirm > OK.
 *
 * Asserted:
 *   1. With an MRP number on the patient record that names no provider: the box raises exactly one
 *      confirm, posts oscarMDS/SendMRP for this document and patient, is answered 409, unticks itself
 *      and stays usable, and the page shows the failure marker. No routing row is written or changed.
 *   2. With the MRP changed to a real provider, the same box on the same page is answered 200, stays
 *      ticked and is disabled, the failure marker is hidden again, and the document is New in that
 *      provider's Inbox. The test login's own routing is unchanged.
 *   3. Forward opens the provider picker for this document and Cancel leaves routing unchanged.
 *   4. The page reported no script error and no console error other than the browser's one line for
 *      the deliberate 409, which the check removes by count after asserting it.
 *
 * Fixtures: the owned FAKE- patient (runWorkflow) and one owned PDF in DOCUMENT_DIR
 * (lib/stored-pdf-documents.js) with its document / ctl_document rows, a patientLabRouting row and a
 * New providerLabRouting row for the test login. The patient's MRP is set to an unused provider
 * number, then to an existing active provider other than the test login, and put back. The routing
 * rows the run adds for that provider (and anyone its Inbox forwarding rules add), and a row a
 * regression would write for the unused number, are owned by the document and removed with it. Cleanup removes the rows and the file and asserts them gone. Another
 * check that reads that provider's Inbox would see the document while the run lasts, so the check
 * must not run concurrently with other checks (live wrapper: EXCLUSIVE=1).
 */
const crypto = require('node:crypto');
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');
const {
  directory, ownedPdfDocuments, seedOwnedPdfDocuments, removeOwnedPdfDocuments, assertOwnedPdfDocumentsRemoved,
} = require('./lib/stored-pdf-documents');
const { expectedSplitRecipients } = require('./lib/stored-document-mutation-fixture');

const NAME = 'document-send-to-mrp';
const TIMEOUT = 30000;
const q = h.sqlString;

/** Set the owned patient's MRP; only the owned patient's row may change. */
function setMrp(s, mrp) {
  const { sql, patient, marker } = s;
  sql.execute(`UPDATE demographic SET provider_no=${q(mrp)} WHERE demographic_no=${patient} AND last_name=${q(marker)}`);
  h.assert(sql.value(`SELECT provider_no FROM demographic WHERE demographic_no=${patient}`) === mrp,
    'The owned patient\'s MRP was not set');
}

/** A provider number no provider has, in the demo range nothing seeds. */
function unusedProviderNumber(sql) {
  for (let attempt = 0; attempt < 50; attempt++) {
    const candidate = `98${String(crypto.randomInt(0, 10000)).padStart(4, '0')}`;
    if (sql.value(`SELECT COUNT(*) FROM provider WHERE provider_no=${q(candidate)}`) === '0') return candidate;
  }
  throw new Error('No unused provider number was found for the refusal case');
}

/** Every routing row of the document, as text a failure message can show. */
function routing(sql, doc) {
  return sql.rows(`SELECT provider_no, status FROM providerLabRouting WHERE lab_type='DOC' AND lab_no=${doc.id}
    ORDER BY provider_no, id`).map(row => row.join(':')).join(', ');
}

/**
 * Tick the page's Send to MRP box and accept its confirm. Returns the oscarMDS/SendMRP response once
 * the page has had it; the box's handler updates the page after that.
 */
async function sendToMrp(page, doc) {
  let response;
  const dialogs = await h.withExpectedDialogs(page, async () => {
    const answered = page.waitForResponse(candidate => candidate.request().method() === 'POST'
      && new URL(candidate.url()).pathname.endsWith('/oscarMDS/SendMRP'), { timeout: TIMEOUT });
    answered.catch(() => {});
    await page.locator(`#mrp_${doc.id}`).click({ timeout: TIMEOUT });
    response = await answered;
  });
  h.assert(dialogs.length === 1 && dialogs[0].type === 'confirm' && /Send to Most Responsible Provider\?/.test(dialogs[0].text),
    `Send to MRP raised ${dialogs.length} dialog(s), not the one "Send to Most Responsible Provider?" confirm`);
  return response;
}

/** The request's form fields, as the page sent them. */
function postedFields(response) {
  return Object.fromEntries(new URLSearchParams(response.request().postData() || ''));
}

/**
 * Take the browser's own report of the deliberate 409 out of the recorder, after asserting it is the
 * only thing there: one 409 response from oscarMDS/SendMRP and, at most, the console line Chromium
 * writes for it. Anything else stays and fails the step.
 */
async function acceptTheRefusal(recorder, since) {
  const refused = entry => entry.status === 409 && /\/oscarMDS\/SendMRP(?:$|\?)/.test(new URL(entry.url).pathname);
  const responses = recorder.badResponses.slice(since.responses);
  h.assert(responses.filter(refused).length === 1, 'The refusal was not recorded as exactly one 409 from oscarMDS/SendMRP');
  recorder.badResponses.splice(recorder.badResponses.indexOf(responses.find(refused)), 1);
  // Chromium logs "Failed to load resource: ... status of 409 (Conflict)" a moment after the response.
  const deadline = Date.now() + 5000;
  const logged = entry => /status of 409 \(/.test(entry.text);
  while (Date.now() < deadline && !recorder.consoleIssues.slice(since.console).some(logged)) {
    await new Promise(resolve => setTimeout(resolve, 100));
  }
  const lines = recorder.consoleIssues.slice(since.console).filter(logged);
  h.assert(lines.length <= 1, `The refusal was logged ${lines.length} times`);
  if (lines.length) recorder.consoleIssues.splice(recorder.consoleIssues.indexOf(lines[0]), 1);
}

async function workflow(s) {
  const { sql, marker, patient, provider, recorder } = s;
  const store = directory('DOCUMENT_DIR', 'DOCUMENT_DIR', 'RX_FAX_DOCUMENT_DIR');
  const [doc] = ownedPdfDocuments(store, marker, [{ key: 'M', pages: 1 }]);
  const owned = () => ({ sql, marker, patient, docs: [doc], files: [doc.file] });
  s.cleanup(() => {
    removeOwnedPdfDocuments(owned());
    assertOwnedPdfDocumentsRemoved(owned());
  });
  const originalMrp = sql.value(`SELECT provider_no FROM demographic WHERE demographic_no=${patient}`);
  s.cleanup(() => setMrp(s, originalMrp));
  const unknown = unusedProviderNumber(sql);
  const mrp = sql.value(`SELECT provider_no FROM provider WHERE status='1' AND provider_no<>${q(provider)}
    AND provider_no REGEXP '^[1-9][0-9]*$' ORDER BY provider_no LIMIT 1`);
  h.assert(mrp, 'No active provider other than the test login exists to be the MRP');

  await s.step('the owned document is linked to the owned patient and New in the test login\'s Inbox', async () => {
    seedOwnedPdfDocuments({ sql, store, patient, provider, docs: [doc] });
    // Routing rows Send to MRP adds (the MRP and anyone its forwarding rules name) belong to the document,
    // and so does the row a regression would write for the unused number: cleanup removes it rather than
    // keeping the fixture.
    doc.routingProviders = [...new Set([...doc.routingProviders, ...expectedSplitRecipients(sql, doc.id, mrp),
      unknown])].sort();
    sql.execute(`INSERT INTO patientLabRouting (demographic_no,lab_no,lab_type,created) VALUES (${patient},${doc.id},'DOC',NOW());
      INSERT INTO providerLabRouting (provider_no,lab_no,lab_type,status) VALUES (${q(provider)},${doc.id},'DOC','N')`);
    h.assert(routing(sql, doc) === `${provider}:N`, 'The owned document is not New in the test login\'s Inbox alone');
  });

  const page = await s.context.newPage();
  try {
    await s.step('the document\'s page shows the patient and the Send to MRP box', async () => {
      await h.gotoApp(page, s.config.baseUrl, `/documentManager/ViewMultiPageDocDisplay?segmentID=${doc.id}`
        + `&providerNo=${encodeURIComponent(provider)}&searchProviderNo=${encodeURIComponent(provider)}&status=N`);
      await page.locator(`#mrp_${doc.id}`).waitFor({ state: 'visible', timeout: TIMEOUT });
      h.assert(await page.locator(`#demofind${doc.id}`).inputValue() === String(patient),
        'The document\'s page does not name the owned patient');
      h.assert(!(await page.locator(`#mrp_${doc.id}`).isChecked()), 'The Send to MRP box starts ticked');
      h.assert(!(await page.locator(`#mrp_fail_${doc.id}`).isVisible()), 'The failure marker shows before anything was sent');
    });

    await s.step('Forward opens the provider picker for the current document', async () => {
      const before = routing(sql, doc);
      await page.locator('input[onclick*="ForwardSelectedRows"]').click();
      const dialog = page.getByRole('dialog', { name: 'Forward Documents', exact: true });
      await dialog.locator('#autocompleteprov').waitFor({ state: 'visible', timeout: TIMEOUT });
      h.assert(await dialog.locator('#forwardList').inputValue() === `${doc.id}:DOC`,
        'The picker did not receive the current document');
      await dialog.getByRole('button', { name: 'Cancel', exact: true }).click();
      h.assert(routing(sql, doc) === before, 'Cancelling Forward changed document routing');
    });

    await s.step('Send to MRP for a patient whose MRP number names no provider is refused, and the page says so', async () => {
      setMrp(s, unknown);
      const before = routing(sql, doc);
      const since = { responses: recorder.badResponses.length, console: recorder.consoleIssues.length };
      const response = await sendToMrp(page, doc);
      h.assert(response.status() === 409, `Send to MRP to a number that names no provider answered HTTP ${response.status()}, not 409`);
      const fields = postedFields(response);
      h.assert(fields.demoId === String(patient) && fields.docLabId === String(doc.id) && fields.docLabType === 'DOC',
        'Send to MRP did not post this document and patient');
      await page.locator(`#mrp_fail_${doc.id}`).waitFor({ state: 'visible', timeout: TIMEOUT });
      h.assert(!(await page.locator(`#mrp_${doc.id}`).isChecked()), 'The box stays ticked after a refusal');
      h.assert(await page.locator(`#mrp_${doc.id}`).isEnabled(), 'The box is disabled after a refusal, so it cannot be tried again');
      h.assert(routing(sql, doc) === before, `A refused Send to MRP changed the routing: ${before} became ${routing(sql, doc)}`);
      h.assert(sql.value(`SELECT COUNT(*) FROM providerLabRouting WHERE provider_no=${q(unknown)}`) === '0',
        'A routing row was written for a number no provider has');
      await acceptTheRefusal(recorder, since);
    });

    await s.step('Send to MRP to an existing provider puts the document in that provider\'s Inbox', async () => {
      setMrp(s, mrp);
      const response = await sendToMrp(page, doc);
      h.assert(response.status() === 200, `Send to MRP to an existing provider answered HTTP ${response.status()}`);
      await page.locator(`#mrp_fail_${doc.id}`).waitFor({ state: 'hidden', timeout: TIMEOUT });
      // The box's handler disables it once the answer is a success.
      await page.waitForFunction(id => document.getElementById(`mrp_${id}`).disabled, doc.id, { timeout: TIMEOUT });
      h.assert(await page.locator(`#mrp_${doc.id}`).isChecked(), 'The box is not ticked after the document was sent');
      h.assert(sql.value(`SELECT COUNT(*) FROM providerLabRouting WHERE lab_type='DOC' AND lab_no=${doc.id}
        AND provider_no=${q(mrp)} AND status='N'`) === '1', `The document is not New in the MRP's Inbox: ${routing(sql, doc)}`);
      h.assert(sql.value(`SELECT COUNT(*) FROM providerLabRouting WHERE lab_type='DOC' AND lab_no=${doc.id}
        AND provider_no=${q(provider)} AND status='N'`) === '1', `The test login's own routing changed: ${routing(sql, doc)}`);
      console.log(`    routing after Send to MRP: ${doc.routingProviders.length} owned recipient(s), rows ${sql.value(
        `SELECT COUNT(*) FROM providerLabRouting WHERE lab_type='DOC' AND lab_no=${doc.id}`)}`);
    });
  } finally {
    await page.close().catch(() => {});
  }
}

if (require.main === module) runWorkflow(NAME, workflow, { openMaster: false });
module.exports = { workflow };
