/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// Adjust Bill (BC) takes the billing date as free text. The server stores it as yyyyMMdd and refuses a text that
// names no certain day, but its error page takes the user away from the form. The page therefore asks for the
// date before it sends the form. This runs the page's own check with the texts the server's test uses.

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const PAGE = fs.readFileSync(path.join(__dirname, '..', 'src', 'main', 'webapp', 'WEB-INF', 'jsp', 'billing', 'CA', 'BC',
  'adjustBill.jsp'), 'utf8');

function submit(stored, typed) {
  const start = PAGE.indexOf('        function isNumeric(n) {');
  const end = PAGE.indexOf('        function popup(', start);
  assert.ok(start > 0 && end > start, 'the submit check is on the page');
  const alerts = [];
  const fields = { status: { value: 'O' }, billingUnit: { value: '1' }, serviceDate: { value: typed, defaultValue: stored } };
  const context = vm.createContext({
    document: { getElementById: (id) => fields[id], forms: [{}] },
    alert: (message) => alerts.push(/key='([^']+)'/.exec(message)[1]),
  });
  vm.runInContext(PAGE.slice(start, end), context);
  const sent = context.checkSubmitType() !== false;
  assert.equal(sent, alerts.length === 0, 'a refusal always says why');
  return sent || alerts;
}

const REFUSED = ['billing.billingCorrection.alert.validServiceDate'];

test('a date in year, month, day order is sent', () => {
  for (const typed of ['20260105', '2026-01-05', '2026/1/5', '2026-1-5', '2026.1.5', ' 2026/01/05 ', '2024/2/29',
    '2026/12/31', '0099/1/5']) {
    assert.equal(submit('20251231', typed), true, typed);
  }
});

test('a text that names no certain day is not sent', () => {
  for (const typed of ['', '260105', '26/1/5', '05012026', '1/5/2026', '2026/1-5', '2026/1', '2026/2/30', '20260230',
    '2025/2/29', '2026/13/1', '2026/0/5', '2026/1/0', '0000/1/5', '2026 1 5', '2026/001/5', 'tomorrow']) {
    assert.deepEqual(submit('20251231', typed), REFUSED, typed);
  }
});

test('an old bill keeps a date nobody changed', () => {
  for (const stored of ['260105', '20260230', '00000000', '']) {
    assert.equal(submit(stored, stored), true, stored);
  }
  assert.deepEqual(submit('260105', '260106'), REFUSED);
});

test('the button for a settled claim works only while a debit request is chosen', () => {
  const start = PAGE.indexOf('        function checkDebitRequest() {');
  const end = PAGE.indexOf('        function showRecord()', start);
  assert.ok(start > 0 && end > start, 'the choice of a debit request is on the page');
  const elements = { submitButton: { style: {}, disabled: true }, DEBITREQUEST: { style: {} } };
  const submissionCode = { value: '0' };
  const context = vm.createContext({
    document: { getElementById: (id) => elements[id], forms: { reprocessBilling: { submissionCode } } },
    ShowElementById: (id) => { elements[id].style.display = ''; },
    HideElementById: (id) => { elements[id].style.display = 'none'; },
  });
  vm.runInContext(PAGE.slice(start, end), context);
  // Enter in a field presses the first button of a form, also a hidden one, and would send the settled claim again.
  for (const [code, works] of [['0', false], ['E', true], ['C', false]]) {
    submissionCode.value = code;
    context.checkDebitRequest();
    assert.equal(!elements.submitButton.disabled, works, code);
    assert.equal(elements.submitButton.style.display === '', works, code);
  }
  // An open claim has no such button.
  delete elements.submitButton;
  context.ShowElementById = context.HideElementById = () => {};
  submissionCode.value = 'E';
  assert.doesNotThrow(() => context.checkDebitRequest());
});
