/**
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
 *
 * Pins the Invoice Reports list print (billingONStatus.jsp submitForm): the form posts to
 * BillingInvoiceListPrint, and more invoices than the per-print limit are refused on the page
 * before anything is sent (#7154 F6, F8).
 *
 * @since 2026-12-10
 */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const jsp = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingONStatus.jsp'), 'utf8');
const js = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/js/billing/CA/ON/billingONStatus.js'), 'utf8');

/** The whole function, taken by matching braces from its declaration in billingONStatus.js. */
function functionSource(name) {
  const start = js.indexOf(`function ${name}(`);
  assert.ok(start >= 0, `${name} is not declared in billingONStatus.js`);
  let depth = 0;
  for (let i = js.indexOf('{', start); i < js.length; i++) {
    if (js[i] === '{') depth++;
    else if (js[i] === '}' && --depth === 0) return js.slice(start, i + 1);
  }
  throw new Error(`${name} has no closing brace`);
}

const submitFormSource = functionSource('submitForm');

function printWith(checkedCount) {
  const alerts = [];
  let submissions = 0;
  const selectors = [];
  const invoiceForm = {
    dataset: { maxInvoices: '100', tooManyMessage: 'FAKE too many' },
    querySelectorAll(selector) {
      selectors.push(selector);
      return Array.from({ length: checkedCount }, (_, i) => ({ name: 'invoiceAction', value: String(i + 1), checked: true }));
    },
    submit() { submissions++; },
  };
  vm.runInNewContext(`${submitFormSource}\nsubmitForm('print');`, {
    document: { invoiceForm },
    window: { alert: message => alerts.push(message) },
  });
  return { alerts, submissions, selectors };
}

test('more invoices than the limit are refused on the page and nothing is sent', () => {
  const result = printWith(101);
  assert.deepEqual(result.alerts, ['FAKE too many']);
  assert.equal(result.submissions, 0);
  assert.deepEqual(result.selectors, ['input[name="invoiceAction"]:checked']);
});

test('exactly the limit submits the list print once without an alert', () => {
  const result = printWith(100);
  assert.deepEqual(result.alerts, []);
  assert.equal(result.submissions, 1);
});

test('the invoice list form posts to the dedicated list print route with the limit and message', () => {
  // The tag holds a <carlos:encode/> attribute value, so read up to the first element inside the form.
  const form = jsp.match(/<form name="invoiceForm"[\s\S]*?(?=<c:choose>)/);
  assert.ok(form, 'billingONStatus.jsp has no invoiceForm');
  assert.match(form[0], /\saction="\$\{pageContext\.request\.contextPath\}\/BillingInvoiceListPrint"/);
  assert.match(form[0], /\smethod="post"/);
  assert.match(form[0], /\sdata-max-invoices="\$\{carlos:forHtmlAttribute\(statusModel\.maxInvoicesPerListPrint\)\}"/);
  assert.match(form[0], /\sdata-too-many-message="<carlos:encode value='\$\{tooManyInvoicesMessage\}' context='htmlAttribute'\/>"/);
  assert.match(jsp, /<fmt:message key="error\.refusal\.billingInvoiceListTooLarge" var="tooManyInvoicesMessage"\/>/);
});

/** Runs checkAll the way the page does: isChecked starts false and persists between calls. */
function checkAllRunner() {
  const context = {};
  vm.runInNewContext(`let isChecked = false;\n${functionSource('checkAll')}`, context);
  return group => context.checkAll(group);
}

test('Action select-all ticks the only invoice box when the list has one invoice', () => {
  const box = { checked: false };
  checkAllRunner()(box);
  assert.equal(box.checked, true);
});

test('Action select-all does nothing and does not throw when the list has no invoices', () => {
  assert.doesNotThrow(() => checkAllRunner()(undefined));
});

test('Action select-all ticks every box, then unticks them on the second click', () => {
  const boxes = [{ checked: false }, { checked: false }];
  const run = checkAllRunner();
  run(boxes);
  assert.deepEqual(boxes.map(b => b.checked), [true, true]);
  run(boxes);
  assert.deepEqual(boxes.map(b => b.checked), [false, false]);
});

test('the ALL bill-type box is checked only from the view model', () => {
  const all = jsp.match(/<input[^>]*id="ALL"[^>]*>/);
  assert.ok(all, 'no #ALL input');
  assert.match(all[0], /\$\{statusModel\.allBillTypesSelected \? 'checked' : ''\}/);
});
