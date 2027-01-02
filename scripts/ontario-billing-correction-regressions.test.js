/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const correction = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingONCorrection.jsp'), 'utf8');
const correctionScript = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/js/billing/CA/ON/billingONCorrection.js'), 'utf8');

// Cut from "function name(" to its matching close brace.
function functionByBraces(source, name) {
  const start = source.indexOf(`function ${name}(`);
  assert.ok(start >= 0, `Missing function ${name}`);
  let depth = 0;
  for (let i = source.indexOf('{', start); i < source.length; i++) {
    if (source[i] === '{') depth++;
    else if (source[i] === '}' && --depth === 0) return source.slice(start, i + 1);
  }
  assert.fail(`Unbalanced braces in ${name}`);
}
function load(names, context) {
  vm.createContext(context);
  for (const name of names) vm.runInContext(functionByBraces(correctionScript, name), context);
  return context;
}

test('changing status on a third-party bill does not throw', () => {
  // A third-party bill renders no payment, payDate, refund or oldPayment inputs.
  const present = {
    thirdParty: { style: {} }, thirdPartyPymnt: { style: {} },
    billTo: { disabled: undefined }, billTotal: { value: '10.00' },
  };
  const context = load(['setDisabledIfPresent', 'checkSettle'], {
    document: { getElementById: id => present[id] || null },
  });
  for (const status of ['P', 'O', 'S']) {
    assert.doesNotThrow(() => context.checkSettle(status), status);
  }
  context.checkSettle('O');
  assert.equal(present.billTo.disabled, true);
  context.checkSettle('P');
  assert.equal(present.billTo.disabled, false);
});

test('first-party bills still toggle every payment input', () => {
  const ids = ['payment', 'oldPayment', 'payDate', 'refund', 'billTo'];
  const present = { thirdParty: { style: {} }, thirdPartyPymnt: { style: {} }, billTotal: { value: '10.00' } };
  for (const id of ids) present[id] = { disabled: undefined, value: '' };
  const context = load(['setDisabledIfPresent', 'checkSettle'], {
    document: { getElementById: id => present[id] || null },
  });
  context.checkSettle('O');
  for (const id of ids) assert.equal(present[id].disabled, true, id);
  context.checkSettle('P');
  for (const id of ids) assert.equal(present[id].disabled, false, id);
  context.checkSettle('S');
  assert.equal(present.payment.value, '10.00');
});

test('every rendered fee row is validated', () => {
  const alerts = [];
  const select = value => ({ options: [{ value }], selectedIndex: 0 });
  const elements = {
    provider_no: select('999998'), status: select('O'), payProgram: select('HCP'),
    xml_appointment_date: { value: '2026-01-15' },
  };
  for (let i = 0; i < 8; i++) elements[`billingamount${i}`] = { value: '10.00', select() {}, focus() {} };
  // A prefix-named sibling must never be mistaken for a fee row.
  elements.billingamounttmp0 = { value: 'not a number' };
  const context = load(['validateAllItems', 'validateNum', 'parseDate'], {
    document: { getElementById: id => elements[id] || null },
    alert: message => alerts.push(message),
  });
  elements.billingamount7.value = 'abc';
  assert.equal(context.validateAllItems(), false);
  assert.deepEqual(alerts, ['Item value must be numeric.']);
  elements.billingamount7.value = '12.34';
  assert.equal(context.validateAllItems(), true);
});

test('the correction form posts the version of the bill it was rendered from', () => {
  // BillingCorrectionController refuses the save as stale when the bill changed since (#7154 A18).
  const start = correction.indexOf('/billing/CA/ON/UpdateBillingONCorrection" method="post">');
  assert.ok(start >= 0, 'Missing the correction form');
  const form = correction.slice(start, correction.indexOf('</form>', start));
  assert.ok(form.includes('<input type="hidden" name="correctionVersion" '
    + 'value="${carlos:forHtmlAttribute(correctionModel.correctionVersion)}"/>'));
});

test('search3rdParty passes the allowlisted billTo field path to ViewOnSearch3rdBillAddr', () => {
  assert.match(correction, /<carlos:script\s+src="\/js\/billing\/CA\/ON\/billingONCorrection\.js"/);
  assert.match(correction, /data-on-click="billing\.correction\.searchThirdParty"\s+data-field="billTo"/);
  const opened = [];
  const context = load(['search3rdParty'], {
    contextPath: '/carlos',
    popupPage: (h, w, url) => opened.push({ h, w, url }),
  });
  context.search3rdParty('billTo');
  assert.equal(opened.length, 1);
  assert.equal(opened[0].h, '600');
  assert.equal(opened[0].w, '700');
  const parsed = new URL(opened[0].url, 'https://example.invalid');
  assert.equal(parsed.pathname, '/carlos/billing/CA/ON/ViewOnSearch3rdBillAddr');
  assert.equal(parsed.searchParams.get('param'), "document.forms[1].elements['billTo'].value");
});
