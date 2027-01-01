/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// Enter in a field or on a ticked box makes the browser press the first submit button of the form. On these pages that
// button submits claim files to the Ministry, deletes them there, or bills every ticked row. The rendered pages are
// checked for the place of the handler by MailboxPagesIntegrationTest and BatchBillingPageJspIntegrationTest.

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const pages = path.join(__dirname, '../src/main/webapp/WEB-INF/jsp');
const mailboxScript = path.join(__dirname, '../src/main/webapp/js/mcedt/mailbox.js');

function isStopped(handler, key, tagName, type) {
  let stopped = false;
  handler({ key, target: { tagName, type }, preventDefault: () => { stopped = true; } });
  return stopped;
}

function loadMailboxBlockEnter() {
  const source = fs.readFileSync(mailboxScript, 'utf8');
  const match = /'mcedt\.mailbox\.blockEnter':\s*\([^)]*\)\s*=>\s*\{([\s\S]*?)\n        \}/.exec(source);
  assert.ok(match, 'mcedt.mailbox.blockEnter handler not found in js/mcedt/mailbox.js');
  return new Function('event', match[1]);
}

function assertEnterGuard(handler) {
  for (const type of ['checkbox', 'text', 'radio']) {
    assert.equal(isStopped(handler, 'Enter', 'INPUT', type), true, type);
    assert.equal(isStopped(handler, ' ', 'INPUT', type), false, `space on ${type}`);
    assert.equal(isStopped(handler, 'Tab', 'INPUT', type), false, `tab on ${type}`);
  }
  for (const type of ['submit', 'button', 'image', 'reset', 'file']) {
    assert.equal(isStopped(handler, 'Enter', 'INPUT', type), false, type);
  }
  assert.equal(isStopped(handler, 'Enter', 'BUTTON', 'submit'), false);
}

for (const page of ['mcedt/mailbox/upload.jsp', 'mcedt/mailbox/sent.jsp']) {
  test(`${page}: Enter sends nothing unless a button has the focus`, () => {
    const jsp = fs.readFileSync(path.join(pages, page), 'utf8');
    const attrs = [...jsp.matchAll(/data-on-keydown="mcedt\.mailbox\.blockEnter"/g)];
    assert.equal(attrs.length, 1);
    assert.match(jsp, /<carlos:script\s+src="\/js\/mcedt\/mailbox\.js"/);
    assertEnterGuard(loadMailboxBlockEnter());
  });
}

test('billing/CA/ON/batchBilling.jsp: Enter sends nothing unless a button has the focus', () => {
  const jsp = fs.readFileSync(path.join(pages, 'billing/CA/ON/batchBilling.jsp'), 'utf8');
  assert.equal([...jsp.matchAll(/data-on-keydown="billing\.batch\.blockEnter"/g)].length, 1);
  assert.match(jsp, /<carlos:script\s+src="\/js\/billing\/CA\/ON\/batchBilling\.js"/);
  const src = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/billing/CA/ON/batchBilling.js'), 'utf8');
  let handler;
  vm.runInNewContext(src, {
    carlosPage: {
      start() {},
      on(type, map) {
        if (type === 'keydown') handler = map['billing.batch.blockEnter'];
      },
    },
    document: {},
    window: {},
  });
  assert.equal(typeof handler, 'function');
  assertEnterGuard(event => handler(null, event));
});
