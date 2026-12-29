/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const test = require('node:test');
const vm = require('node:vm');

const read = file => fs.readFileSync(`src/main/webapp/${file}`, 'utf8');
const script = read('js/demographic/record-details.js');
const labels = read('js/demographic/record-labels-and-alerts.js');
const page = read('WEB-INF/jsp/demographic/edit.jsp');

/** What the Validate button of the Master Record shows for this answer. */
function shown(answer) {
  const start = script.indexOf('function validateHC()');
  assert.ok(start >= 0);
  // The labels as the page hands them over: each shows as the name of its data attribute.
  const dataset = new Proxy({}, { get: (_, name) => (page.includes(
    ` data-${name.replace(/[A-Z]/g, letter => `-${letter.toLowerCase()}`)}=`) ? `[${name}]` : undefined) });
  const alerts = [];
  const context = vm.createContext({ document: { currentScript: { dataset } },
    recordDetailsData: { contextPath: '/carlos' },
    jQuery: Object.assign(() => ({ val: () => 'FAKE' }), { ajax: request => request.success(answer) }) });
  vm.runInContext(labels.slice(0, labels.indexOf('function showAlert')), context);
  context.showAlert = message => alerts.push(String(message));
  vm.runInContext(`${script.slice(start)}\nvalidateHC();`, context);
  assert.equal(alerts.length, 1);
  return alerts[0];
}

test('a card the Ministry did not check is not called invalid', () => {
  assert.equal(shown({ checked: false, valid: false, responseCode: null, ebsFaultCode: 'EHCAU0015',
    ebsFaultDescription: 'Expired credentials', responseDescription: 'Health card could not be checked' }),
  '[msgHealthCardNotChecked]\n[msgHealthCardNotCheckedReason] Expired credentials (EHCAU0015)');
});
test('a check that failed without a reason names none', () => {
  assert.equal(shown({ checked: false, valid: false, ebsFaultCode: null, ebsFaultDescription: null }),
    '[msgHealthCardNotChecked]');
});
test('the answer about a checked card is shown as it is', () => {
  assert.equal(shown({ checked: true, valid: false, responseCode: '65', responseDescription: 'FAKE answer' }),
    'FAKE answer');
});
