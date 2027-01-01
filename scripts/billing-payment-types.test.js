/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const root = path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/billing/CA/ON');
const csrfScript = fs.readFileSync(path.join(__dirname, '../src/main/webapp/billing/CA/ON/payment-type-csrf.js'), 'utf8');
const script = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/billing/CA/ON/editBillingPaymentType.js'), 'utf8');
for (const action of ['createType', 'saveType']) {
  test(`${action} waits for bootstrap and sends one protected form parameter without a manual header`, async () => {
    let resolve;
    const ready = new Promise(r => { resolve = r; });
    const requests = [];
    const tokenInput = { value: '' };
    const context = vm.createContext({
      window: { csrfTokenReady: ready },
      document: { getElementById: () => ({ value: 'Synthetic' }), querySelector: () => tokenInput },
      $: { ajax: request => requests.push(request) }, alert: () => assert.fail('unexpected alert'),
    });
    vm.runInContext(csrfScript, context); vm.runInContext(script, context);
    const pending = context[action]();
    await context[action](); // repeated activation while token retrieval is pending
    await Promise.resolve(); assert.equal(requests.length, 0);
    tokenInput.value = 'synthetic-token'; resolve(); await pending;
    assert.equal(requests.length, 1);
    assert.equal(requests[0].data['CSRF-TOKEN'], 'synthetic-token');
    assert.equal(requests[0].headers, undefined, 'CSRFGuard already adds the XHR header');
    await context[action]();
    assert.equal(requests.length, 1, 'pending AJAX blocks another activation');
    requests[0].complete();
    await context[action]();
    assert.equal(requests.length, 2, 'completion permits another request');
  });
  test(`${action} fails visibly without submitting when token bootstrap fails`, async () => {
    const alerts = []; let sent = false;
    const context = vm.createContext({
      window: { csrfTokenReady: Promise.reject(new Error('fixture fetch failure')) },
      document: { getElementById: () => ({ value: 'Synthetic' }), querySelector: () => ({ value: '' }) },
      $: { ajax: () => { sent = true; } }, alert: text => alerts.push(text),
    });
    vm.runInContext(csrfScript, context); vm.runInContext(script, context); await context[action]();
    assert.equal(sent, false); assert.equal(alerts.length, 1); assert.match(alerts[0], /Reload and try again/);
  });
}

for (const tokenInput of [null, { value: '' }]) {
  test(`missing token fails visibly after bootstrap (${tokenInput === null ? 'absent input' : 'empty input'})`, async () => {
    const alerts = [];
    const context = vm.createContext({ window: {}, document: { querySelector: () => tokenInput }, alert: text => alerts.push(text) });
    vm.runInContext(csrfScript, context);
    assert.equal(await context.paymentTypeCsrfToken(), null);
    assert.equal(alerts.length, 1);
  });
}
const managePaymentTypeScript = fs.readFileSync(
  path.join(__dirname, '../src/main/webapp/js/billing/CA/ON/manageBillingPaymentType.js'), 'utf8');
const managePaymentTypeDataset = {
  dtLanguageUrl: '/carlos/library/DataTables/i18n/en-GB.json',
  deleteUrl: '/carlos/billing/CA/ON/removePaymentType',
  listUrl: '/carlos/billing/CA/ON/managePaymentType',
  msgResponseError: 'Error happened after getting response!',
  msgDeleteSuccess: 'Successed deleting the payment type!',
  msgDeleteFailed: 'Failed to delete the payment type, reason:',
  msgUnknownError: 'Unknown error happened!',
};

function managePaymentTypeFixture(send) {
  const alerts = [];
  const dtCalls = [];
  const location = { href: 'payment-list' };
  const clickActions = {};
  const starters = {};
  const table = { dataset: { ...managePaymentTypeDataset } };
  const context = vm.createContext({
    window: {
      alert: text => alerts.push(text),
      location,
      jQuery: () => ({ DataTable: options => dtCalls.push(options) }),
    },
    carlosPage: {
      start: (name, fn) => { starters[name] = fn; },
      on: (type, handlers) => { if (type === 'click') Object.assign(clickActions, handlers); },
      send,
    },
  });
  vm.runInContext(managePaymentTypeScript, context);
  starters['billing.paymentType'](table);
  return {
    alerts,
    dtCalls,
    location,
    click: (id = '17') => {
      let prevented = false;
      const done = clickActions['billing.paymentType.remove'](
        { getAttribute: name => (name === 'data-paymentTypeId' ? id : null) },
        { preventDefault() { prevented = true; } }
      );
      return Promise.resolve(done).then(() => prevented);
    },
  };
}

for (const rejected of [false, true]) {
  test(`delete ${rejected ? 'alerts and unlocks after failed send' : 'guards in-flight request and sends the selected id'}`, async () => {
    let resolve;
    let reject;
    const requests = [];
    const fixture = managePaymentTypeFixture((url, data) => new Promise((yes, no) => {
      requests.push({ url, data });
      resolve = yes;
      reject = no;
    }));
    assert.deepEqual(JSON.parse(JSON.stringify(fixture.dtCalls)), [{
      order: [],
      language: { url: '/carlos/library/DataTables/i18n/en-GB.json' },
    }]);
    const first = fixture.click('17');
    await fixture.click('17');
    assert.equal(requests.length, 1, 'pending delete is not repeated');
    assert.equal(requests[0].url, '/carlos/billing/CA/ON/removePaymentType');
    assert.deepEqual(JSON.parse(JSON.stringify(requests[0].data)), { paymentTypeId: '17' });
    if (rejected) {
      reject(new Error('Security token unavailable'));
      assert.equal(await first, true);
      assert.deepEqual(fixture.alerts, ['Security token unavailable']);
      assert.equal(fixture.location.href, 'payment-list');
    } else {
      resolve({ json: async () => ({ ret: 1, reason: 'In use' }) });
      assert.equal(await first, true);
      assert.deepEqual(fixture.alerts, ['Failed to delete the payment type, reason:In use']);
    }
    const second = fixture.click('17');
    assert.equal(requests.length, 2, 'completed or failed request permits retry');
    resolve({ json: async () => ({ ret: 0 }) });
    await second;
    assert.equal(fixture.location.href, '/carlos/billing/CA/ON/managePaymentType');
  });
}

for (const result of [null, {}, { ret: '1', reason: 'Already exists' }, { ret: '0' }, { ret: 0 }]) {
  test(`save response ${JSON.stringify(result)} only navigates after explicit success`, () => {
    const alerts = []; let navigated = 0;
    const context = vm.createContext({ alert: text => alerts.push(text), history: { back: () => navigated++ } });
    vm.runInContext(csrfScript, context); context.paymentTypeSaveResult(result);
    const success = result && (result.ret === '0' || result.ret === 0);
    assert.equal(navigated, success ? 1 : 0); assert.equal(alerts.length, 1);
    assert.equal(alerts[0], success ? 'Success' : result?.reason || 'Payment type was not saved.');
  });
}
test('transport failure produces readable text and does not navigate', () => {
  const alerts = [];
  const context = vm.createContext({ alert: text => alerts.push(text), history: { back: () => assert.fail('unexpected navigation') } });
  vm.runInContext(csrfScript, context);
  context.paymentTypeRequestFailed(null, 'timeout', null);
  context.paymentTypeRequestFailed(null, '', new Error('synthetic failure'));
  context.paymentTypeRequestFailed(null, '', '');
  assert.deepEqual(alerts, ['timeout', 'Error: synthetic failure', 'Unknown error happened!']);
});

for (const result of [null, {}, { ret: 1, reason: 'This payment type has been used in some payment!' },
  { ret: '1', reason: 'Invalid paymentTypeId' }, { ret: '0invalid' }, { ret: '0' }, { ret: 0 }]) {
  test(`delete response ${JSON.stringify(result)} only redirects after explicit success`, async () => {
    let calls = 0;
    const fixture = managePaymentTypeFixture(async () => {
      calls++;
      return { json: async () => result };
    });
    await fixture.click();
    const success = result && (result.ret === '0' || result.ret === 0);
    assert.equal(fixture.location.href, success
      ? '/carlos/billing/CA/ON/managePaymentType' : 'payment-list');
    assert.equal(fixture.alerts.length, 1);
    if (result?.reason) assert.equal(fixture.alerts[0], 'Failed to delete the payment type, reason:' + result.reason);
    if (success) assert.match(fixture.alerts[0], /deleting the payment type/);
    await fixture.click();
    assert.equal(calls, 2, 'application errors must not leave delete locked');
  });
}

test('delete transport failure alerts, stays on the list and permits retry', async () => {
  let calls = 0;
  const fixture = managePaymentTypeFixture(async () => {
    calls++;
    throw Object.assign(new Error('The answer has the status 503'), { status: 503 });
  });
  await fixture.click();
  assert.deepEqual(fixture.alerts, ['The answer has the status 503']);
  assert.equal(fixture.location.href, 'payment-list');
  await fixture.click();
  assert.equal(calls, 2);
});

test('manageBillingPaymentType.jsp wires DataTable and delete handler without inline scripts', () => {
  const source = fs.readFileSync(path.join(root, 'manageBillingPaymentType.jsp'), 'utf8');
  assert.match(source, /<carlos:scriptPolicy\/>/);
  assert.match(source, /data-on-click="billing\.paymentType\.remove"/);
  assert.doesNotMatch(source, /<script\b/i);
});

test('transport failure prefers server reason, then error detail, then HTTP status', () => {
  const alerts = [];
  const context = vm.createContext({ alert: text => alerts.push(text) });
  vm.runInContext(csrfScript, context);
  context.paymentTypeRequestFailed({ responseJSON: { reason: 'Already exists' }, status: 409 }, 'error', 'Conflict');
  context.paymentTypeRequestFailed({ status: 403 }, 'error', 'Forbidden');
  context.paymentTypeRequestFailed({ status: 503 }, 'error', '');
  assert.deepEqual(alerts, ['Already exists', 'Forbidden', 'HTTP 503']);
});
test('failed token bootstrap releases the request guard for retry', async () => {
  const input = { value: '' };
  const context = vm.createContext({ window: {}, document: { querySelector: () => input }, alert() {} });
  vm.runInContext(csrfScript, context);
  assert.equal(await context.paymentTypeBeginRequest(), null);
  input.value = 'synthetic-token';
  assert.equal(await context.paymentTypeBeginRequest(), 'synthetic-token');
});

// csrf-token.jspf installs window.csrfTokenReady on DOMContentLoaded. A click on an
// already-rendered button can beat that, and the handler must wait rather than report
// a bootstrap failure. The listener order below is the hostile one: the token helper
// registers first, so the fragment's listener only installs the promise afterwards.
test('token retrieval waits for DOMContentLoaded when bootstrap has not installed its promise', async () => {
  const alerts = []; const input = { value: '' }; const listeners = [];
  const window = { csrfTokenReady: null };
  const document = {
    readyState: 'loading',
    querySelector: () => input,
    addEventListener: (event, callback) => { if (event === 'DOMContentLoaded') listeners.push(callback); },
  };
  const context = vm.createContext({ window, document, alert: text => alerts.push(text), Promise });
  vm.runInContext(csrfScript, context);
  const pending = context.paymentTypeCsrfToken();
  await Promise.resolve();
  assert.equal(listeners.length, 1, 'the helper must wait for the bootstrap event');
  assert.equal(alerts.length, 0, 'a pending bootstrap is not a failure');
  listeners.push(() => { // the fragment's own listener, registered after the helper's
    input.value = 'synthetic-token';
    window.csrfTokenReady = Promise.resolve();
  });
  document.readyState = 'interactive';
  for (const listener of [...listeners]) listener();
  assert.equal(await pending, 'synthetic-token');
  assert.equal(alerts.length, 0);
});

// A rejected window.csrfTokenReady stays rejected for the life of the document, so
// releasing the in-flight guard alone never makes a failed bootstrap retryable. The
// helper must refetch, the way efmformmanager.jsp does.
function csrfRetryContext(fetchCsrfToken, scriptSource = 'https://host/carlos/billing/CA/ON/payment-type-csrf.js') {
  const input = { value: '' };
  const alerts = [];
  const context = vm.createContext({
    window: { csrfTokenReady: Promise.reject(new Error('fixture bootstrap failure')) },
    document: {
      readyState: 'complete',
      querySelector: () => input,
      currentScript: { src: scriptSource },
    },
    fetchCsrfToken,
    alert: text => alerts.push(text),
  });
  vm.runInContext(csrfScript, context);
  return { context, input, alerts };
}

test('a rejected bootstrap is recovered by refetching the token', async () => {
  const requested = [];
  const { context, input, alerts } = csrfRetryContext(async contextPath => {
    requested.push(contextPath);
    input.value = 'refetched-token';
  });
  assert.equal(await context.paymentTypeBeginRequest(), 'refetched-token');
  assert.deepEqual(requested, ['https://host/carlos'], 'the context path comes from the script URL');
  assert.equal(alerts.length, 0, 'a recovered bootstrap is not reported as a failure');
  context.paymentTypeRequestComplete();
  assert.equal(await context.paymentTypeBeginRequest(), 'refetched-token', 'the guard still releases');
});

test('a refetch that also fails reports the failure and submits nothing', async () => {
  const { context, alerts } = csrfRetryContext(() => Promise.reject(new Error('fixture refetch failure')));
  assert.equal(await context.paymentTypeBeginRequest(), null);
  assert.deepEqual(alerts, ['Security token unavailable. Reload and try again.']);
});

for (const [source, expectedPrefix] of [
  ['https://host/billing/CA/ON/payment-type-csrf.js', 'https://host'],
  ['/billing/CA/ON/payment-type-csrf.js', ''],
]) {
  test(`root deployment recovers failed bootstrap with script source ${source}`, async () => {
    const prefixes = [];
    const { context, input, alerts } = csrfRetryContext(async prefix => {
      prefixes.push(prefix);
      input.value = 'root-token';
    }, source);
    assert.equal(await context.paymentTypeBeginRequest(), 'root-token');
    assert.deepEqual(prefixes, [expectedPrefix]);
    assert.equal(alerts.length, 0);
  });
}

test('no refetch is attempted when the script URL does not reveal a context path', async () => {
  const alerts = [];
  const context = vm.createContext({
    window: { csrfTokenReady: Promise.reject(new Error('fixture bootstrap failure')) },
    document: { readyState: 'complete', querySelector: () => ({ value: '' }) },
    fetchCsrfToken: () => assert.fail('refetch needs a context path'),
    alert: text => alerts.push(text),
  });
  vm.runInContext(csrfScript, context);
  assert.equal(await context.paymentTypeCsrfToken(), null);
  assert.equal(alerts.length, 1);
});
