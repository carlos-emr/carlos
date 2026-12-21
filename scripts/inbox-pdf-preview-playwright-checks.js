#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * The document preview for a provider whose "Display Document As" preference is PDF.
 *
 * WHY THIS CHECK EXISTS. With that preference the document viewer (documentManager/ViewShowDocument),
 * which is also each document card of the Inbox's preview mode, shows the stored file through the
 * browser's own PDF viewer instead of page images. It used to embed the display route in an <object>.
 * Every page's baseline Content-Security-Policy carries object-src 'none' (#6903), so the browser
 * refused the <object> and the preview was blank: the clinician saw no document and no error, only a
 * console message. The preview now frames the display route, which that policy leaves to the
 * same-origin rules. Every other check runs with the default preference (page images), so none of
 * them showed the PDF preview at all.
 *
 * User path (as the shared test login, its preference set to PDF for the run):
 *   the document viewer popup (documentManager/ViewShowDocument?inWindow=true, as the E-Chart's
 *   Documents list and the Inbox's document links open it);
 *   Inbox (Schedule > Inbox) > preview mode, filtered to the owned patient > the document's card.
 *
 * Asserted, for the popup and for the card:
 *   1. The preview holds exactly one frame, #docPDF_<id>, and the page has no <object>, <embed> or
 *      <applet> (the elements the policy refuses).
 *   2. The frame's address is the display route for exactly that document, and the frame has a real
 *      size on screen.
 *   3. The frame's own request reached the server and was answered 200 with application/pdf, shown
 *      inline (not as a download), and the display route serves exactly the stored file's bytes.
 *   4. The page reported no Content-Security-Policy violation and no console error (the workflow
 *      session's strict page check, which failed this check while the preview was an <object>).
 *
 * Fixtures: the owned FAKE- patient (runWorkflow; its NULL HIN set to '' as the Inbox name search
 * needs) and one owned 2-page PDF in DOCUMENT_DIR (lib/stored-pdf-documents.js) with its document /
 * ctl_document rows, a patientLabRouting row and a New providerLabRouting row for the test login.
 * The test login's display_document_as preference is set to PDF and put back as it was (the row
 * removed if there was none). Cleanup removes the rows and the file and asserts them gone. Another check
 * that reads the login's viewer mode or Inbox would see both while the run lasts, so the check must not run
 * concurrently with other checks (live wrapper: EXCLUSIVE=1).
 */
const crypto = require('node:crypto');
const fs = require('node:fs');
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');
const {
  directory, ownedPdfDocuments, seedOwnedPdfDocuments, removeOwnedPdfDocuments, assertOwnedPdfDocumentsRemoved,
} = require('./lib/stored-pdf-documents');
const { openInbox, openSidebar, setMode, search } = require('./inbox-file-forward-playwright-checks');

const NAME = 'inbox-pdf-preview';
const TIMEOUT = 30000;
const PREFERENCE = 'display_document_as';
const q = h.sqlString;
const digest = bytes => crypto.createHash('sha256').update(bytes).digest('hex');

/**
 * Set the test login's document display preference to PDF for the run; cleanup puts every row of it
 * back as it was and removes any row the run added.
 */
function preferPdf(s) {
  const { sql, provider } = s;
  const where = `provider_no=${q(provider)} AND name=${q(PREFERENCE)}`;
  const snapshot = () => JSON.stringify(sql.rows(`SELECT id, IFNULL(value,'<null>') FROM property WHERE ${where} ORDER BY id`));
  const before = sql.rows(`SELECT id, value, IF(value IS NULL,1,0) FROM property WHERE ${where} ORDER BY id`);
  const beforeSnapshot = snapshot();
  h.assert(before.every(([id]) => /^[1-9]\d*$/.test(id)), 'Invalid preference identity');
  s.cleanup(() => {
    const ids = before.map(([id]) => id);
    sql.execute(`DELETE FROM property WHERE ${where}${ids.length ? ` AND id NOT IN (${ids.join(',')})` : ''}`);
    for (const [id, value, isNull] of before) {
      sql.execute(`UPDATE property SET value=${isNull === '1' ? 'NULL' : q(value)} WHERE id=${id} AND ${where}`);
    }
    h.assert(snapshot() === beforeSnapshot, 'The test login\'s document display preference was not put back');
  });
  if (before.length) sql.execute(`UPDATE property SET value='PDF' WHERE ${where}`);
  else sql.execute(`INSERT INTO property (name, value, provider_no) VALUES (${q(PREFERENCE)}, 'PDF', ${q(provider)})`);
  h.assert(sql.value(`SELECT GROUP_CONCAT(DISTINCT value) FROM property WHERE ${where}`) === 'PDF',
    'The test login\'s document display preference is not PDF');
}

/**
 * Assert the PDF preview of `doc` inside `scope` (a page or a frame): one frame on the display route,
 * sized, answered with the document's PDF. `page` is the top-level page whose responses carry the
 * frame's request.
 */
async function assertFramedPdf(s, { page, scope, doc, frameResponse, where }) {
  const container = scope.locator(`#docDispPDF_${doc.id}`);
  await container.waitFor({ state: 'attached', timeout: TIMEOUT });
  // The page's script fills the preview in after it loads; wait for what it put there, whatever it is.
  await scope.locator(`#docDispPDF_${doc.id} > *`).first().waitFor({ state: 'attached', timeout: TIMEOUT });
  const shownElements = await container.evaluate(node => [...node.children].map(child => child.tagName.toLowerCase()));
  h.assert(JSON.stringify(shownElements) === '["iframe"]',
    `${where}: the preview holds ${shownElements.map(tag => `<${tag}>`).join(', ')}, not one frame`
      + (shownElements.includes('object') ? ' (the page\'s policy, object-src \'none\', refuses an <object>: the preview is blank)' : ''));
  const frame = scope.locator(`#docDispPDF_${doc.id} > iframe#docPDF_${doc.id}`);
  h.assert(await frame.count() === 1, `${where}: the preview frame is not #docPDF_${doc.id}`);
  const refused = await scope.locator('object, embed, applet').count();
  h.assert(refused === 0, `${where}: the page still has ${refused} <object>/<embed>/<applet>, which the page's policy refuses`);
  h.assert(await scope.locator(`#displayDocumentAs_${doc.id}`).inputValue() === 'PDF',
    `${where}: the viewer did not take the login's PDF preference`);

  const src = await frame.getAttribute('src');
  const address = new URL(src, scope.url());
  h.assert(address.pathname.endsWith('/documentManager/ManageDocument') && address.searchParams.get('method') === 'display'
    && address.searchParams.get('doc_no') === String(doc.id),
  `${where}: the preview frame does not show the display route for document ${doc.id}: ${src}`);
  const box = await frame.boundingBox();
  h.assert(box && box.width > 200 && box.height > 200,
    `${where}: the preview frame has no real size on screen (${box ? `${box.width}x${box.height}` : 'not laid out'})`);

  const response = await frameResponse;
  h.assert(response.status() === 200, `${where}: the preview frame's request answered HTTP ${response.status()}`);
  const headers = response.headers();
  h.assert(/^application\/pdf\b/i.test(headers['content-type'] || ''),
    `${where}: the preview frame was answered with ${headers['content-type']}, not application/pdf`);
  h.assert(/^inline\b/i.test(headers['content-disposition'] || ''),
    `${where}: the preview frame was answered as ${headers['content-disposition']}, not shown inline`);
  h.assert((headers['x-content-type-options'] || '').toLowerCase() === 'nosniff',
    `${where}: the framed document was served without nosniff`);
  // The same request again, read in full: the browser's own PDF viewer does not expose the bytes.
  const served = await s.context.request.get(address.href);
  h.assert(served.ok(), `${where}: the display route answered HTTP ${served.status()}`);
  h.assert(digest(await served.body()) === doc.sha, `${where}: the display route served bytes other than the stored file`);
  console.log(`    ${where}: frame ${Math.round(box.width)}x${Math.round(box.height)}, ${headers['content-type']}, ${headers['content-disposition']}`);
  return page;
}

/**
 * The display route's response for `doc`, as the page (or any frame in it) requests it. Start waiting
 * before the page loads; it is awaited only once the preview's element has been asserted.
 */
function displayResponse(page, doc) {
  const response = page.waitForResponse(response => {
    const url = new URL(response.url());
    return url.pathname.endsWith('/documentManager/ManageDocument') && url.searchParams.get('method') === 'display'
      && url.searchParams.get('doc_no') === String(doc.id);
  }, { timeout: TIMEOUT });
  // Until it is awaited, a timeout here (no frame ever asked for the document) must not end the run as
  // an unhandled rejection before cleanup; the awaited promise still rejects.
  response.catch(() => {});
  return response;
}

async function workflow(s) {
  const { sql, marker, patient, provider } = s;
  const store = directory('DOCUMENT_DIR', 'DOCUMENT_DIR', 'RX_FAX_DOCUMENT_DIR');
  const [doc] = ownedPdfDocuments(store, marker, [{ key: 'P', pages: 2 }]);
  const owned = () => ({ sql, marker, patient, docs: [doc], files: [doc.file] });
  s.cleanup(() => {
    removeOwnedPdfDocuments(owned());
    assertOwnedPdfDocumentsRemoved(owned());
  });
  preferPdf(s);

  await s.step('the owned document is in the test login\'s Inbox, New, for the owned patient', async () => {
    seedOwnedPdfDocuments({ sql, store, patient, provider, docs: [doc] });
    doc.sha = digest(fs.readFileSync(doc.file));
    sql.execute(`INSERT INTO patientLabRouting (demographic_no,lab_no,lab_type,created) VALUES (${patient},${doc.id},'DOC',NOW());
      INSERT INTO providerLabRouting (provider_no,lab_no,lab_type,status) VALUES (${q(provider)},${doc.id},'DOC','N')`);
    // The harness patient has a NULL HIN; the Inbox name search matches `hin LIKE '%%'`, which NULL never
    // satisfies, so give the owned patient the empty HIN the demographic form itself stores.
    sql.execute(`UPDATE demographic SET hin='' WHERE demographic_no=${patient} AND last_name=${q(marker)} AND hin IS NULL`);
    h.assert(sql.value(`SELECT COUNT(*) FROM providerLabRouting WHERE lab_type='DOC' AND lab_no=${doc.id}
      AND provider_no=${q(provider)} AND status='N'`) === '1', 'The owned document is not New in the test login\'s Inbox');
  });

  await s.step('the document viewer shows the PDF in a frame on the display route, with no policy violation', async () => {
    const viewer = await s.context.newPage();
    try {
      const shown = displayResponse(viewer, doc);
      await h.gotoApp(viewer, s.config.baseUrl, `/documentManager/ViewShowDocument?segmentID=${doc.id}&inWindow=true`);
      await assertFramedPdf(s, { page: viewer, scope: viewer, doc, frameResponse: shown, where: 'viewer' });
    } finally {
      await viewer.close().catch(() => {});
    }
  });

  await s.step('Inbox > preview mode: the document\'s card shows the PDF in a frame on the display route', async () => {
    const inbox = await openInbox(s.schedule, s.context, s.recorder, 'inbox-pdf-preview');
    try {
      await setMode(inbox, 'list');
      await openSidebar(inbox);
      await inbox.locator('#statusNew').check();
      await inbox.locator('#specificPatients').check();
      await inbox.locator('#inputLastName').fill(marker);
      await search(inbox);
      const shown = displayResponse(inbox, doc);
      await setMode(inbox, 'preview');
      const card = inbox.locator(`#inboxViewItems .document-card[data-lab-type="DOC"][data-segment-id="${doc.id}"]`);
      await card.waitFor({ state: 'attached', timeout: TIMEOUT });
      h.assert(await inbox.locator('#inboxViewItems .document-card').count() === 1,
        'Preview mode, filtered to the owned patient, does not show exactly the owned document');
      // Cards are lazy frames: scroll the card in so it loads.
      await card.scrollIntoViewIfNeeded({ timeout: TIMEOUT });
      const handle = await card.locator('iframe').first().elementHandle({ timeout: TIMEOUT });
      const frame = await handle.contentFrame();
      h.assert(frame, 'The document card has no viewer frame');
      await frame.waitForLoadState('load', { timeout: TIMEOUT });
      await assertFramedPdf(s, { page: inbox, scope: frame, doc, frameResponse: shown, where: 'Inbox card' });
    } finally {
      await inbox.close().catch(() => {});
    }
  });
}

if (require.main === module) runWorkflow(NAME, workflow, { openMaster: false });
module.exports = { workflow };
