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

const JSP = fs.readFileSync(path.join(__dirname, '..', 'src', 'main', 'webapp', 'WEB-INF', 'jsp', 'billing', 'CA', 'BC',
  'adjustBill.jsp'), 'utf8');
const SCRIPT = fs.readFileSync(path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'billing', 'CA', 'BC',
  'adjustBill.js'), 'utf8');

function pageMessageKey(attrName) {
  const attr = new RegExp(`${attrName}="\\$\\{carlos:forHtmlAttribute\\((\\w+)\\)\\}"`).exec(JSP);
  assert.ok(attr, `adjustBill.jsp sets ${attrName}`);
  const msg = new RegExp(`<fmt:message key="([^"]+)" var="${attr[1]}"/>`).exec(JSP);
  assert.ok(msg, `adjustBill.jsp resolves ${attr[1]}`);
  return msg[1];
}

function loadAdjustBill({ getElementById, forms, dataset = {} }) {
  assert.match(JSP, /<carlos:script\s+src="\/js\/billing\/CA\/BC\/adjustBill\.js"/,
    'adjustBill.jsp loads adjustBill.js');
  assert.match(JSP, /data-start="billing\.bc\.adjustBill\.init"/,
    'adjustBill.jsp initializes adjustBill.js');
  const alerts = [];
  const startHandlers = {};
  const eventHandlers = { submit: {}, change: {} };
  const context = vm.createContext({
    window: {
      alert: (message) => alerts.push(message),
      focus() {},
      close() {},
      addEventListener() {},
    },
    document: { getElementById, forms },
    carlosPage: {
      start: (name, fn) => { startHandlers[name] = fn; },
      on: (type, map) => {
        if (eventHandlers[type]) Object.assign(eventHandlers[type], map);
      },
    },
  });
  vm.runInContext(SCRIPT, context);
  assert.equal(typeof startHandlers['billing.bc.adjustBill.init'], 'function', 'adjustBill.js registers init');
  startHandlers['billing.bc.adjustBill.init']({ dataset });
  return { alerts, eventHandlers };
}

function submit(stored, typed) {
  assert.match(JSP, /data-on-submit="billing\.bc\.adjustBill\.checkSubmit"/,
    'adjustBill.jsp runs the submit check');
  const fields = { status: { value: 'O' }, billingUnit: { value: '1' }, serviceDate: { value: typed, defaultValue: stored } };
  const { alerts, eventHandlers } = loadAdjustBill({
    getElementById: (id) => fields[id],
    forms: [{}],
    dataset: {
      msgValidDate: pageMessageKey('data-msg-valid-date'),
      msgValidUnit: pageMessageKey('data-msg-valid-unit'),
      msgSelectWcb: pageMessageKey('data-msg-select-wcb'),
    },
  });
  const checkSubmit = eventHandlers.submit['billing.bc.adjustBill.checkSubmit'];
  assert.equal(typeof checkSubmit, 'function', 'adjustBill.js registers checkSubmit');
  let prevented = false;
  checkSubmit({}, { preventDefault: () => { prevented = true; } });
  const sent = !prevented;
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
  assert.match(JSP, /data-on-change="billing\.bc\.adjustBill\.checkDebitRequest"/,
    'adjustBill.jsp checks debit requests on change');
  const elements = { submitButton: { style: {}, disabled: true }, DEBITREQUEST: { style: {} } };
  const submissionCode = { value: '0' };
  const { eventHandlers } = loadAdjustBill({
    getElementById: (id) => elements[id],
    forms: { reprocessBilling: { submissionCode } },
  });
  const check = eventHandlers.change['billing.bc.adjustBill.checkDebitRequest'];
  assert.equal(typeof check, 'function', 'adjustBill.js registers checkDebitRequest');
  // Enter in a field presses the first button of a form, also a hidden one, and would send the settled claim again.
  for (const [code, works] of [['0', false], ['E', true], ['C', false]]) {
    submissionCode.value = code;
    check();
    assert.equal(!elements.submitButton.disabled, works, code);
    assert.equal(elements.submitButton.style.display === '', works, code);
  }
  // An open claim has no such button.
  delete elements.submitButton;
  submissionCode.value = 'E';
  assert.doesNotThrow(() => check());
});
