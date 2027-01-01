/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const source = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingONReview.jsp'), 'utf8');
const button = source.match(/<input\s+type="([^"]+)"\s+id="settlePrintBtn"[\s\S]*?\/>\s*\n/);
assert.ok(button, 'The rendered review template must expose the settle/print control');

test('Settle & Print uses native submission through the form validation hook', () => {
  assert.equal(button[1], 'submit');
  assert.match(source, /<form\b[^>]*name="titlesearch"[\s\S]*?data-on-submit="billing\.review\.save"/);
});

test('clicking Settle & Print works when a request field shadows form.submit', () => {
  // The browser sends the form to the address of the button. A script that called form.submit() would find the field.
  const control = button[0].slice(button[0].lastIndexOf('<input'));
  assert.match(control, /formaction="\$\{pageContext\.request\.contextPath\}\/billing\/CA\/ON\/BillingONSettlePrint"/);
  assert.doesNotMatch(control, /onclick=/);
});

test('every button of the review sends the form to an address of its own', () => {
  const targets = [...source.matchAll(/formaction="\$\{pageContext\.request\.contextPath\}\/billing\/CA\/ON\/(\w+)"/g)].map(match => match[1]);
  assert.deepEqual(new Set(targets), new Set(['billingView', 'BillingONSaveAddAnother', 'BillingONSavePrint', 'BillingONSettlePrint']));
  assert.match(source, /<form\b[^>]*action="[^"]*\/billing\/CA\/ON\/BillingONSave"/);
  assert.doesNotMatch(source, /billingAction/);
});
