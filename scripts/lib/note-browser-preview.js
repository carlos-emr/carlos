/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// OnLoad selects the first encounter after the parent document loads. Replacing
// the iframe before its own load completes can abort scripts in the preview.
async function waitForNotePreview(page, timeout = 20000) {
  await page.waitForFunction(() => {
    const preview = document.querySelector('#docdisp iframe')?.contentDocument;
    if (preview?.readyState !== 'complete' || preview.URL === 'about:blank') return false;
    const url = new URL(preview.URL);
    return url.pathname.endsWith('/CaseManagementEntry')
      && url.searchParams.get('method') === 'displayNotes'
      && url.searchParams.get('notes2print') === document.querySelector('#encounterlist').value;
  }, null, { timeout });
}

module.exports = { waitForNotePreview };
