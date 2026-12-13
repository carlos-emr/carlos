/* Copyright (c) 2026 CARLOS Contributors. GPL version 2 or later. */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');
const script = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/manageFaxes.js'), 'utf8');
const start = script.indexOf('function resend(');
const end = script.indexOf('function cancel(', start);
assert.ok(start >= 0 && end > start);
test('stored fax destinations use encoded data attributes for delegated resends', () => {
  const fragment = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/admin/faxStatusResults.jspf'), 'utf8');
  assert.doesNotMatch(fragment, /\sonclick=/);
  assert.match(fragment, /data-destination="<carlos:encode value='<%= faxJob\.getDestination\(\) %>' context="htmlAttribute"/);
});
function run(answer, loaded = true) {
  const requests = [], alerts = [];
  const answers = Array.isArray(answer) ? [...answer] : [answer];
  const element = { attr: () => '/admin/ManageFaxes.do', prop: () => element };
  const jquery = () => element;
  jquery.ajax = (request) => requests.push(request);
  const context = vm.createContext({ $: jquery, prompt: () => answers.length ? answers.shift() : null,
    carlosPhoneInput: {...require('../src/main/webapp/share/javascript/carlosPhoneInput'),
      messageText: reading => reading.messageKey}, manageFaxesExtensionNotice: 'Extension is not dialled',
    alert: (message) => alerts.push(message), manageFaxesResendPrompt: 'Resend',
    manageFaxesFaxNumbersInvalid: 'Invalid' });
  if (!loaded) delete context.carlosPhoneInput;
  context.window = context;
  vm.runInContext(script.slice(start, end), context);
  context.resend(42, '+442079460100', 'status42');
  return { requests, alerts };
}
for (const [input, normalized] of [
  ['+44 20 7946 0100', '+44 20 7946 0100'], ['011442079460100', '011442079460100'],
  ['(250) 555-0101', '250-555-0101'], ['604=555-0101', '604-555-0101'],
]) {
  test(`resend submits ${input} as an encoded form field without losing international intent`, () => {
    const { requests, alerts } = run(input);
    assert.equal(alerts.length, 0);
    assert.equal(requests.length, 1);
    assert.equal(requests[0].method, 'POST');
    assert.equal(typeof requests[0].data, 'object');
    assert.equal(requests[0].data.faxNumber, normalized);
    assert.equal(new URLSearchParams(requests[0].data).get('faxNumber'), normalized);
    if (normalized.startsWith('+')) assert.match(new URLSearchParams(requests[0].data).toString(), /faxNumber=%2B/);
  });
}
for (const input of [null, '', '123', '555-0101', '1234567', '+1234567890123456', '1234567abc', '++1234567']) {
  test(`resend does not submit cancelled or malformed input ${JSON.stringify(input)}`, () => {
    const { requests, alerts } = run(input);
    assert.equal(requests.length, 0);
    assert.equal(alerts.length, input === null ? 0 : 1);
  });
}

test('resend preserves a refused answer for correction and posts only the corrected fax', () => {
  const {requests, alerts} = run(['555-0101', '(604) 555-0101 x22']);
  assert.deepEqual(alerts, ['phone.error.areaCodeNeeded', 'Extension is not dialled']);
  assert.equal(requests.length, 1);
  assert.equal(requests[0].data.faxNumber, '604-555-0101 ext. 22');
});

test('an unchanged resend reuses the destination on the locked job', () => {
  const {requests, alerts} = run('+442079460100');
  assert.equal(requests[0].data.faxNumber, null);
  assert.deepEqual(alerts, []);
});

test('resend without the phone script preserves the exact replacement and the locked-row choice', () => {
  const raw = '  (604) 555-0101 x22  ';
  const {requests} = run(raw, false);
  assert.equal(requests.length, 1);
  assert.equal(new URLSearchParams(requests[0].data).get('faxNumber'), raw);
  assert.equal(run('+442079460100', false).requests[0].data.faxNumber, null);
  for (const empty of [null, '', '  ']) assert.equal(run(empty, false).requests.length, 0);
});
