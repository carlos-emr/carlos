/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');
const h = require('./lib/playwright-harness');
const { medicationSnapshot } = require('./lib/medication-snapshot');
const x = require('./lib/export-content-helpers');
const { captureBpmhPrint } = require('./bpmh-form-playwright-checks');
const { assertPageNotInstalled } = require('./lib/form-print-refusal');

const endpoint = 'https://carlos.test/carlos/formBPMH';
const printEndpoint = 'https://carlos.test/carlos/formBPMHPrint';
const patient = '123', saved = '37';
const note = 'FAKE-PW1234567890abcdef reconciled with the patient';
const instruction = 'FAKE-PW1234567890abcdef continue at discharge';

test('medication snapshots require a valid digest for every source row', () => {
  const snapshot = rows => medicationSnapshot(statement => statement.includes('information_schema.COLUMNS')
    ? [['drugid', 'int'], ['takemin', 'float']] : rows, patient);
  const valid = [['4', 'a'.repeat(64)]];
  assert.equal(snapshot(valid), JSON.stringify(valid));
  assert.throws(() => snapshot([['4', null]]), /missing its identity or digest/);
});

/** The page on which CARLOS says that the printed page of the form is not installed. */
const refusalPage = Buffer.from('<p>The page it prints on comes with the package. No PDF was made.</p>');
const refusal = { status: 422, type: 'text/html;charset=UTF-8', bytes: refusalPage };

function fixture({ bytes = refusalPage, status = 422, type = refusal.type, fields, method = 'POST' } = {}) {
  const state = { clicks: 0, fetches: 0, aborts: 0, disposals: 0, removed: false, fulfilled: [] };
  const frame = {};
  const response = { status: () => status, headers: () => ({ 'content-type': type, [h.APPLICATION_HEADER]: 'none' }),
    body: async () => bytes, dispose: async () => { state.disposals++; } };
  const request = { url: () => printEndpoint, method: () => method, isNavigationRequest: () => true, frame: () => frame,
    postData: () => fields || new URLSearchParams({ 'form.demographicNo': patient, 'form.formId': saved }).toString() };
  const route = { request: () => request,
    fetch: async options => { state.fetches++; assert.deepEqual(options, { maxRedirects: 0, maxRetries: 0, timeout: 40000 }); return response; },
    fulfill: async options => { state.fulfilled.push(options); }, abort: async () => { state.aborts++; } };
  const page = { url: () => `${endpoint}?demographic_no=${patient}&formId=${saved}`, mainFrame: () => frame,
    route: async (matches, handler) => { assert(matches(new URL(printEndpoint))); assert(!matches(new URL(printEndpoint + '-other'))); state.matches = matches; state.handler = handler; },
    unroute: async (matches, handler) => { assert.equal(matches, state.matches); assert.equal(handler, state.handler); state.removed = true; },
    locator: selector => { assert.equal(selector, 'button[formaction$="/formBPMHPrint"]'); return { click: async () => { state.clicks++; if (state.handler) await state.handler(route); } }; },
    // The RED baseline presents the real response but has no download event, just like a viewer navigation.
    waitForEvent: async event => { assert.equal(event, 'download'); throw new Error('No download event for the native inline PDF'); },
    context: () => ({ waitForEvent: async event => { assert.equal(event, 'response'); return response; } }),
  };
  return { page, route, response, request, state, bytes };
}

async function microtasks() { for (let i = 0; i < 20; i++) await Promise.resolve(); }

test('native Print clicks once and shows the browser the page of the refusal without a replay', async () => {
  const f = fixture(), result = await captureBpmhPrint(f.page, { patient, saved });
  assert.equal(f.state.clicks, 1); assert.equal(f.state.fetches, 1); assert.equal(f.state.aborts, 0);
  assert.equal(f.state.disposals, 1); assert.equal(f.state.removed, true);
  assert.equal(result.body, f.bytes); assert.equal(result.status, 422);
  // A 422 in the browser's log would count as a failed load; the caller has the real answer.
  assert.deepEqual(f.state.fulfilled, [{ response: f.response, status: 200, body: f.bytes }]);
});

test('Print waits for the response body and browser fulfillment before disposing and returning', async () => {
  const f = fixture(); let release, done = false;
  f.route.fulfill = async () => new Promise(resolve => { release = resolve; });
  const work = captureBpmhPrint(f.page, { patient, saved }).then(value => { done = true; return value; });
  await microtasks(); assert.equal(done, false); assert.equal(f.state.disposals, 0); assert.equal(f.state.removed, false);
  release(); await work; assert.equal(f.state.disposals, 1); assert.equal(f.state.removed, true);
});

for (const [key, value] of [['method', 'save'], ['form.demographicNo', '124'], ['form.formId', '0']]) {
  test(`a different native ${key} is aborted before transmission`, async () => {
    const fields = new URLSearchParams({ 'form.demographicNo': patient, 'form.formId': saved }); fields.set(key, value);
    const f = fixture({ fields: fields.toString() });
    await assert.rejects(captureBpmhPrint(f.page, { patient, saved }), /Print submitted a (different|retired)/);
    assert.equal(f.state.fetches, 0); assert.equal(f.state.aborts, 1); assert(f.state.removed);
  });
}

test('a duplicate identity or a non-POST request is never forwarded', async () => {
  for (const options of [{ fields: `form.demographicNo=${patient}&form.formId=${saved}&form.formId=38` }, { method: 'GET' }]) {
    const f = fixture(options);
    await assert.rejects(captureBpmhPrint(f.page, { patient, saved }), /Print (submitted|did not submit)/);
    assert.equal(f.state.fetches, 0); assert.equal(f.state.aborts, 1); assert(f.state.removed);
  }
});

test('a native print transport failure is retained and never replayed', async () => {
  const f = fixture(), original = new Error('connection reset');
  f.route.fetch = async () => { f.state.fetches++; throw original; };
  await assert.rejects(captureBpmhPrint(f.page, { patient, saved }), error => error === original);
  assert.equal(f.state.fetches, 1); assert.equal(f.state.fulfilled.length, 0); assert.equal(f.state.aborts, 1); assert(f.state.removed);
});

test('a second native request fails and drains the first request before removing the route', async () => {
  const f = fixture(); let release, secondHandled, done = false;
  const observedSecond = new Promise(resolve => { secondHandled = resolve; });
  f.response.body = async () => new Promise(resolve => { release = () => resolve(f.bytes); });
  f.page.locator = () => ({ click: async () => {
    const first = f.state.handler(f.route); await microtasks();
    await f.state.handler(f.route); secondHandled(); await first;
  } });
  const work = captureBpmhPrint(f.page, { patient, saved }); work.then(() => { done = true; }, () => { done = true; });
  await observedSecond; assert.equal(f.state.fetches, 1); assert.equal(f.state.aborts, 1);
  assert.equal(done, false); assert.equal(f.state.removed, false);
  release(); await assert.rejects(work, /more than one BPMH request/);
  assert.equal(f.state.fetches, 1); assert.equal(f.state.disposals, 1); assert(f.state.removed);
});

test('another frame or a changed endpoint is never proof of the native print', async () => {
  for (const change of [{ frame: () => ({}) }, { url: () => endpoint + '?method=print' }]) {
    const f = fixture(); Object.assign(f.request, change);
    await assert.rejects(captureBpmhPrint(f.page, { patient, saved }), /did not submit the native BPMH form/);
    assert.equal(f.state.fetches, 0); assert.equal(f.state.aborts, 1); assert(f.state.removed);
  }
});

test('a click failure removes the route and retains its original error', async () => {
  const f = fixture(), original = new Error('Print button click failed');
  f.page.locator = () => ({ click: async () => { throw original; } });
  await assert.rejects(captureBpmhPrint(f.page, { patient, saved }), error => error === original);
  assert.equal(f.state.fetches, 0); assert(f.state.removed);
});

test('body and fulfillment failures dispose the response and remain fatal', async () => {
  for (const part of ['body', 'fulfill']) {
    const f = fixture(), original = new Error(`${part} failed`);
    (part === 'body' ? f.response : f.route)[part] = async () => { throw original; };
    await assert.rejects(captureBpmhPrint(f.page, { patient, saved }), error => error === original);
    assert.equal(f.state.fetches, 1); assert.equal(f.state.disposals, 1); assert.equal(f.state.aborts, 1); assert(f.state.removed);
  }
});

test('abort, response disposal and route cleanup errors cannot erase a failed native response', async () => {
  const f = fixture(), bodyFailure = new Error('body failed'), abortFailure = new Error('abort failed'), disposeFailure = new Error('dispose failed'), cleanupFailure = new Error('unroute failed');
  f.response.body = async () => { throw bodyFailure; }; f.response.dispose = async () => { throw disposeFailure; };
  f.route.abort = async () => { f.state.aborts++; throw abortFailure; };
  f.page.unroute = async () => { throw cleanupFailure; };
  const contains = (error, expected) => error === expected || error.errors?.some(child => contains(child, expected));
  await assert.rejects(captureBpmhPrint(f.page, { patient, saved }), error => [bodyFailure, abortFailure, disposeFailure, cleanupFailure].every(expected => contains(error, expected)));
  assert.equal(f.state.fetches, 1); assert.equal(f.state.aborts, 1);
});

test('a no-op native Print fails within its budget and removes its route', async t => {
  t.mock.timers.enable({ apis: ['setTimeout'] });
  const f = fixture(); f.page.locator = () => ({ click: async () => {} });
  const work = captureBpmhPrint(f.page, { patient, saved }); work.catch(() => {});
  await microtasks(); t.mock.timers.tick(40000);
  await assert.rejects(work, /no completed native BPMH response within 40000ms/);
  assert.equal(f.state.fetches, 0); assert(f.state.removed);
});

function printStep() {
  const source = fs.readFileSync(path.join(__dirname, 'bpmh-form-playwright-checks.js'), 'utf8');
  const start = source.indexOf("  await s.step('Print says that the printed page is not installed', async () => {");
  const end = source.indexOf("\n  await s.step('GET and HEAD carrying the save", start);
  assert(start > 0 && end > start);
  return source.slice(start, end);
}

function runPrintStep(f, forms = '1') {
  const sandbox = { h, form: f.page, patient, saved, captureBpmhPrint, assertPageNotInstalled,
    sql: { value: () => forms }, s: { step: async (_, body) => body() } };
  return vm.runInNewContext(`(async () => { ${printStep()} })()`, sandbox);
}

test('the Print step accepts the explanation of CARLOS and checks that nothing was stored', async () => {
  const f = fixture();
  await runPrintStep(f);
  assert.equal(f.state.clicks, 1); assert.equal(f.state.fetches, 1); assert(f.state.removed);
  await assert.rejects(runPrintStep(fixture(), '2'), /Print stored another form/);
});

for (const [label, change] of [['HTTP 500', { status: 500 }], ['login redirect', { status: 302 }], ['a page without the reason', { bytes: Buffer.from('<p>Error</p>') }],
  ['an empty PDF', { status: 200, type: 'application/pdf', bytes: Buffer.from('%PDF-1.4') }]]) {
  test(`${label} is a failure of the Print step and reaches the browser unchanged`, async () => {
    const f = fixture(change);
    await assert.rejects(runPrintStep(f), /Print answered HTTP/);
    assert.deepEqual(f.state.fulfilled, [{ response: f.response, body: f.bytes }]); assert(f.state.removed);
  });
}

test('BPMH draft textareas preserve leading newlines when redisplayed', () => {
  const {parseFragment} = require('parse5');
  const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/form/pharmaForms/formBPMH.jsp'), 'utf8');
  const fields = [...jsp.matchAll(/<textarea name="([^"]+)"[^>]*>[\s\S]*?<\/textarea>/g)]
    .filter(([markup]) => markup.includes('${carlos:'));
  assert.deepEqual(fields.map(([, name]) => name), ['bpmhReportedUse', 'bpmhInstruction', 'form.note']);
  for (const [markup, name] of fields) {
    for (const draft of ['', 'No leading newline', '\nFirst line', '\n\nTwo blank lines']) {
      const rendered = markup.replace(/\$\{carlos:[^}]+\}/, () => draft);
      const textarea = parseFragment(rendered).childNodes[0];
      assert.equal(textarea.childNodes.map(node => node.value).join(''), draft, name);
    }
  }
});

test('formBPMH submits 257 chart medicines and counts only patient-reported additions', () => {
  const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/form/pharmaForms/formBPMH.jsp'), 'utf8');
  const start = jsp.indexOf("const rows = document.getElementById('bpmhMedicationRows');");
  const end = jsp.indexOf('$("#editFamilyDr").click(', start);
  assert.ok(start > 0 && end > start);

  const listeners = {};
  const entries = Array.from({ length: 257 }, (_, i) => ({ chartId: String(i + 1) }));
  function reportedRow() {
    const input = {
      attrs: {}, focus() { this.focused = true; },
      setAttribute(k, v) { this.attrs[k] = v; }, removeAttribute(k) { delete this.attrs[k]; },
      setCustomValidity(message) { this.validity = message; }, reportValidity() { this.reported = true; },
    };
    return { input, querySelector: selector => selector === '[name="bpmhReportedMedication"]' && input };
  }
  const form = { addEventListener(event, fn) { listeners[event] = fn; } };
  const add = { addEventListener(event, fn) { listeners.add = fn; } };
  const rows = {
    dataset: { rowLimitMessage: 'Translated patient-reported medication limit' },
    closest: () => form, append: row => entries.push(row),
    addEventListener(event, fn) { listeners.remove = fn; },
    querySelectorAll(selector) {
      const inputs = entries.filter(entry => entry.input).map(entry => entry.input);
      if (selector === 'input[name="bpmhReportedMedication"]:not([type="hidden"])') return inputs;
      if (selector === '[data-bpmh-limit-invalid]') return inputs.filter(input => input.attrs['data-bpmh-limit-invalid']);
      throw new Error('Unexpected row selector ' + selector);
    },
  };
  const template = { content: { cloneNode: reportedRow } };
  vm.runInNewContext(jsp.slice(start, end), { document: { getElementById: id => ({
    bpmhMedicationRows: rows, bpmhAddReportedMedication: add, bpmhReportedMedicationTemplate: template,
  }[id]) } });
  function submits() {
    let allowed = true;
    listeners.submit({ preventDefault() { allowed = false; } });
    return allowed;
  }
  assert.equal(add.disabled, false);
  assert.equal(submits(), true);
  for (let i = 0; i < 256; i++) listeners.add();
  assert.ok(entries.at(-1).input.focused);
  assert.equal(add.disabled, true);
  assert.equal(submits(), true);
  listeners.add();
  assert.equal(entries.length, 257 + 256);

  const excess = reportedRow();
  entries.push(excess);
  assert.equal(submits(), false);
  assert.equal(excess.input.validity, rows.dataset.rowLimitMessage);
  assert.equal(excess.input.reported, true);
  listeners.remove({ target: { closest: () => ({ closest: () => ({ remove: () => entries.splice(257, 1) }) }) } });
  assert.equal(excess.input.validity, '');
  assert.equal(submits(), true);
  assert.equal(entries.filter(row => row.chartId).length, 257);
});
