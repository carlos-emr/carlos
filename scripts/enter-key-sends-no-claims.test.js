/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// Enter in a field or on a ticked box makes the browser press the first submit button of the form. On these pages that
// button submits claim files to the Ministry, deletes them there, or bills every ticked row. The rendered pages are
// checked for the place of the handler by MailboxPagesIntegrationTest and BatchBillingPageJspIntegrationTest.

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');

const pages = path.join(__dirname, '../src/main/webapp/WEB-INF/jsp');

function isStopped(handler, key, tagName, type) {
  let stopped = false;
  handler({ key, target: { tagName, type }, preventDefault: () => { stopped = true; } });
  return stopped;
}

for (const page of ['mcedt/mailbox/upload.jsp', 'mcedt/mailbox/sent.jsp', 'billing/CA/ON/batchBilling.jsp']) {
  test(`${page}: Enter sends nothing unless a button has the focus`, () => {
    const handlers = [...fs.readFileSync(path.join(pages, page), 'utf8').matchAll(/onkeydown="([^"]+)"/g)];
    assert.equal(handlers.length, 1);
    const handler = new Function('event', handlers[0][1]);

    for (const type of ['checkbox', 'text', 'radio']) {
      assert.equal(isStopped(handler, 'Enter', 'INPUT', type), true, type);
      assert.equal(isStopped(handler, ' ', 'INPUT', type), false, `space on ${type}`);
      assert.equal(isStopped(handler, 'Tab', 'INPUT', type), false, `tab on ${type}`);
    }
    for (const type of ['submit', 'button', 'image', 'reset', 'file']) {
      assert.equal(isStopped(handler, 'Enter', 'INPUT', type), false, type);
    }
    assert.equal(isStopped(handler, 'Enter', 'BUTTON', 'submit'), false);
  });
}
