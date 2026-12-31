/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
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
  const fragment = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/admin/faxStatusResults.jsp'), 'utf8');
  assert.doesNotMatch(fragment, /\sonclick=/);
  assert.match(fragment, /data-destination="\$\{carlos:forHtmlAttribute\(fax\.destination\)\}"/);
});
function run(answer, loaded = true) {
  const requests = [], alerts = [];
  const answers = Array.isArray(answer) ? [...answer] : [answer];
  const element = { prop: () => element };
  const jquery = () => element;
  jquery.ajax = (request) => requests.push(request);
  const context = vm.createContext({ $: jquery, config: {contextPath: '/carlos'}, prompt: () => answers.length ? answers.shift() : null,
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
    assert.equal(requests[0].url, '/carlos/admin/ManageFaxesResend');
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

function verifyFromRow(outcome, accepted, response) {
  const fragment = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/admin/faxStatusResults.jsp'), 'utf8');
  assert.ok(fragment.includes('data-fax-action="' + outcome + '"'));
  let click;
  const prompts = [], requests = [], alerts = [], disabled = [], refresh = [];
  const $ = selector => ({
    ready(fn) { fn(); }, autocomplete() {}, submit() {},
    on(event, target, fn) {
      if (selector === '#results' && event === 'click' && target === 'button[data-fax-action]') click = fn;
    },
    prop(name, value) { assert.equal(name, 'disabled'); disabled.push(value); return this; },
    trigger(event) { refresh.push([selector, event]); },
  });
  $.post = (url, data) => {
    requests.push({url, ...data});
    return {
      done(fn) { if (response) fn(response); return this; },
      fail(fn) { if (!response) fn(); return this; },
      always(fn) { fn(); },
    };
  };
  vm.runInNewContext(script, {$, document: {currentScript: {dataset: {contextPath: '/carlos'}}}, flatpickr() {},
    confirm(message) { prompts.push(message); return accepted; },
    alert(message) { alerts.push(message); }});
  click.call({dataset: {faxAction: outcome}, closest(selector) {
    assert.equal(selector, '[data-job-id]');
    return {dataset: {jobId: '42', status: 'status3'}};
  }});
  assert.equal(prompts.length, 1);
  assert.ok(prompts[0].includes(outcome === 'delivered' ? 'Fax 42 was delivered' : 'Fax 42 was neither delivered nor queued'));
  return {requests, alerts, disabled, refresh};
}

for (const outcome of ['delivered', 'notDelivered']) {
  test('dismissing ' + outcome + ' leaves the fax and controls untouched', () => {
    assert.deepEqual(verifyFromRow(outcome, false), {requests: [], alerts: [], disabled: [], refresh: []});
  });

  test('confirming ' + outcome + ' records only that decision for the selected row and reloads the queue', () => {
    const state = verifyFromRow(outcome, true, {success: true});
    assert.deepEqual(state.requests, [{url: '/carlos/admin/ManageFaxesVerifyDelivery', jobId: '42',
      outcome: outcome === 'delivered' ? 'DELIVERED' : 'NOT_DELIVERED'}]);
    assert.deepEqual(state.disabled, [true, false]);
    assert.deepEqual(state.alerts, []);
    assert.deepEqual(state.refresh, [['#reportForm', 'submit']]);
  });
}

test('refused and failed verification show an alert and restore the controls without retrying', () => {
  for (const response of [{success: false}, null]) {
    const state = verifyFromRow('notDelivered', true, response);
    assert.equal(state.requests.length, 1);
    assert.equal(state.alerts.length, 1);
    assert.deepEqual(state.disabled, [true, false]);
    assert.deepEqual(state.refresh, response ? [['#reportForm', 'submit']] : []);
  }
});

test('cancel failure alerts the server message when present and falls back to the generic label', () => {
  const cancelStart = script.indexOf('function cancel(');
  const cancelEnd = script.indexOf('function verifyDelivery(', cancelStart);
  assert.ok(cancelStart >= 0 && cancelEnd > cancelStart);
  for (const [payload, expected] of [
    [{success: false, message: 'Fax already transmitted'}, 'Fax already transmitted'],
    [{success: false}, 'Cancel failed'],
  ]) {
    const alerts = [];
    const element = {
      attr: () => 'false',
      prop() { return this; },
      css() { return this; },
      text() { return this; },
      remove() { return this; },
    };
    const jquery = () => element;
    jquery.ajax = (request) => request.success(payload);
    const context = vm.createContext({
      $: jquery,
      config: {contextPath: '/carlos'},
      confirm: () => true,
      alert: (message) => alerts.push(message),
      manageFaxesCancelConfirm: 'Confirm?',
      manageFaxesLocalCancelConfirm: 'Confirm local?',
      manageFaxesCancelledStatusLabel: 'CANCELLED',
      manageFaxesErrorLabel: 'ERROR',
      manageFaxesCancelFailed: 'Cancel failed',
    });
    vm.runInContext(script.slice(cancelStart, cancelEnd), context);
    context.cancel(42, 'status42');
    assert.deepEqual(alerts, [expected]);
  }
});

for (const [localOnly, address] of [['true', '/carlos/admin/ManageFaxesCancelLocally'], ['false', '/carlos/admin/ManageFaxesCancel'],
  [undefined, '/carlos/admin/ManageFaxesCancel']]) {
  test(`a fax marked local-only=${localOnly} is cancelled at ${address}`, () => {
    const requests = [];
    const element = { attr: name => name === 'data-local-only' ? localOnly : undefined, prop() { return this; } };
    const jquery = () => element;
    jquery.ajax = request => requests.push(request);
    const context = vm.createContext({ $: jquery, config: {contextPath: '/carlos'}, confirm: () => true,
      manageFaxesCancelConfirm: '', manageFaxesLocalCancelConfirm: '' });
    vm.runInContext(script.slice(script.indexOf('function cancel('), script.indexOf('function verifyDelivery(')), context);
    context.cancel(42, 'status42');
    assert.deepEqual(requests.map(({url, method, data}) => ({url, method, data: {...data}})),
      [{url: address, method: 'POST', data: {jobId: 42}}]);
  });
}
