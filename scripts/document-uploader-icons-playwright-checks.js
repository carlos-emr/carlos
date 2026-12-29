#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * document-uploader-icons — issue #6945 (MED1-D20-06): the document uploader's buttons showed no
 * icons, and the Remove button beside each chosen file was an empty box.
 *
 * WHY THIS CHECK EXISTS. The uploader draws its Add, Upload and Reset buttons, the drop area and the
 * per-file Remove button with Font Awesome icons but never loaded the icon stylesheet, so every icon
 * was blank. Add, Upload and Reset still had their text; Remove has none, so a user who chose the
 * wrong file saw an empty red box and had no way to tell it removed the file, and a screen reader
 * announced an unnamed button. The page now loads the stylesheet and names the Remove button.
 *
 * User path: Schedule ▸ Inbox ▸ Doc Upload (documentManager/ViewDocumentUploader, popup) ▸ choose a
 * PDF ▸ the Remove button beside it.
 *
 * Asserted:
 *   1. The Add, Upload and Reset buttons and the drop area show their icons in the Font Awesome face.
 *   2. After choosing a file, its Remove button shows its icon and is named Remove (aria-label and
 *      title), and clicking it takes the file off the list.
 *
 * Fixtures: a one-page PDF written to a temporary directory and removed with it. Nothing is
 * uploaded.
 *
 * Expected: PASS. Without the fix step 1 fails: the icons have no glyph.
 */
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { runWorkflow } = require('./lib/workflow-session');
const { assertFontAwesomeIcons } = require('./lib/font-awesome-icons');

const TIMEOUT = 30000;

/** A minimal one-page PDF, enough for the uploader to list it. */
function writeProbePdf(dir) {
  const objects = ['<< /Type /Catalog /Pages 2 0 R >>', '<< /Type /Pages /Kids [3 0 R] /Count 1 >>',
    '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 200] >>'];
  let body = '%PDF-1.4\n';
  const offsets = objects.map((object, index) => {
    const offset = body.length;
    body += `${index + 1} 0 obj\n${object}\nendobj\n`;
    return offset;
  });
  const xref = body.length;
  body += `xref\n0 ${objects.length + 1}\n0000000000 65535 f \n`
    + offsets.map(offset => `${String(offset).padStart(10, '0')} 00000 n \n`).join('')
    + `trailer\n<< /Size ${objects.length + 1} /Root 1 0 R >>\nstartxref\n${xref}\n%%EOF\n`;
  const file = path.join(dir, 'uploader-icon-probe.pdf');
  fs.writeFileSync(file, body);
  return file;
}

async function workflow(s) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-uploader-icons-'));
  s.cleanup(() => fs.rmSync(dir, { recursive: true, force: true }));
  const pdf = writeProbePdf(dir);
  let uploader;

  await s.step('the uploader\'s buttons and drop area show their icons', async () => {
    const { page: inbox } = await ui.clickOpensPopupOrNavigates(s.schedule, s.schedule.locator('#inboxLink').first(),
      { context: s.context, recorder: s.recorder, label: 'inbox', timeout: TIMEOUT });
    uploader = await s.popup(inbox, inbox.locator('a[href*="ViewDocumentUploader" i]').first(), 'doc-uploader');
    h.assert(h.pathOnly(uploader.url()).endsWith('/documentManager/ViewDocumentUploader'), 'Doc Upload did not open the document uploader');
    await uploader.locator('#btnUpload').waitFor({ state: 'visible', timeout: TIMEOUT });
    const checked = await assertFontAwesomeIcons(uploader,
      uploader.locator('.fileupload-buttonbar .fa-solid, #drop-area .fa-solid'), 'document uploader', 4);
    h.assert(checked === 4, `The uploader shows ${checked} icons, not the 4 of Add, Upload, Reset and the drop area`);
  });

  await s.step('a chosen file\'s Remove button shows its icon, is named, and removes the file', async () => {
    await uploader.locator('#fileInput').setInputFiles(pdf);
    const row = uploader.locator('#fileList tr', { hasText: 'uploader-icon-probe.pdf' });
    await row.waitFor({ state: 'visible', timeout: TIMEOUT });
    const remove = row.locator('button.btn-remove');
    await assertFontAwesomeIcons(uploader, remove.locator('.fa-solid'), 'Remove button');
    const label = await remove.getAttribute('aria-label');
    h.assert(label && label.trim().length > 0, 'The Remove button has no accessible name');
    h.assert(await remove.getAttribute('title') === label, 'The Remove button has no matching hover title');
    h.assert(await uploader.getByRole('button', { name: label }).count() === 1, `No button is named "${label}" for the chosen file`);
    await remove.click();
    await row.waitFor({ state: 'detached', timeout: TIMEOUT });
    h.assert(await uploader.locator('#fileList tr').count() === 0, 'Remove did not take the file off the list');
    await uploader.close();
  });
}

if (require.main === module) runWorkflow('document-uploader-icons', workflow);
module.exports = { workflow };
