/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');
const h = require('./lib/playwright-harness');
const { medicationSnapshot } = require('./lib/medication-snapshot');
const x = require('./lib/export-content-helpers');
const { captureBpmhPrint, assertBpmhPdf, retainBpmhPdf } = require('./bpmh-form-playwright-checks');

const endpoint = 'https://carlos.test/carlos/formBPMH';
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

// A complete, generated PDF lets the controls exercise actual Poppler extraction without external fixtures.
function pdf(lines = [note, instruction], { continuation = true, fontSize = 10, xPosition = 40 } = {}) {
  const escaped = value => value.replace(/([\\()])/g, '\\$1');
  const pageLines = [lines, ...(continuation ? [['BPMH medication instruction notes', ...lines]] : [])];
  const objects = ['<< /Type /Catalog /Pages 2 0 R >>',
    `<< /Type /Pages /Kids [${pageLines.map((_, i) => `${4 + i * 2} 0 R`).join(' ')}] /Count ${pageLines.length} >>`,
    '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>'];
  for (const [i, content] of pageLines.entries()) {
    const stream = `BT /F1 ${fontSize} Tf ${xPosition} 740 Td ${content.map(line => `(${escaped(line)}) Tj 0 -18 Td`).join('\n')} ET`;
    objects.push(`<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 3 0 R >> >> /Contents ${5 + i * 2} 0 R >>`,
      `<< /Length ${Buffer.byteLength(stream)} >>\nstream\n${stream}\nendstream`);
  }
  let text = '%PDF-1.4\n'; const offsets = [0];
  for (const [i, object] of objects.entries()) { offsets.push(Buffer.byteLength(text)); text += `${i + 1} 0 obj\n${object}\nendobj\n`; }
  const at = Buffer.byteLength(text);
  text += `xref\n0 ${offsets.length}\n0000000000 65535 f \n${offsets.slice(1).map(offset => `${String(offset).padStart(10, '0')} 00000 n \n`).join('')}`;
  return Buffer.from(`${text}trailer\n<< /Size ${offsets.length} /Root 1 0 R >>\nstartxref\n${at}\n%%EOF\n`);
}

function fixture({ bytes = pdf(), status = 200, type = 'application/pdf', fields, method = 'POST' } = {}) {
  const state = { clicks: 0, fetches: 0, aborts: 0, disposals: 0, removed: false, fulfilled: [] };
  const frame = {};
  const response = { status: () => status, headers: () => ({ 'content-type': type, 'content-disposition': 'inline; filename=history_bpmh_123_bpmh_template_marked.pdf' }),
    body: async () => bytes, dispose: async () => { state.disposals++; } };
  const request = { url: () => endpoint, method: () => method, isNavigationRequest: () => true, frame: () => frame,
    postData: () => fields || new URLSearchParams({ method: 'print', 'form.demographicNo': patient, 'form.formId': saved }).toString() };
  const route = { request: () => request,
    fetch: async options => { state.fetches++; assert.deepEqual(options, { maxRedirects: 0, maxRetries: 0, timeout: 40000 }); return response; },
    fulfill: async options => { state.fulfilled.push(options); }, abort: async () => { state.aborts++; } };
  const page = { url: () => `${endpoint}?demographic_no=${patient}&formId=${saved}`, mainFrame: () => frame,
    route: async (matches, handler) => { assert(matches(new URL(endpoint))); assert(!matches(new URL(endpoint + '-other'))); state.matches = matches; state.handler = handler; },
    unroute: async (matches, handler) => { assert.equal(matches, state.matches); assert.equal(handler, state.handler); state.removed = true; },
    locator: selector => { assert.equal(selector, 'button[name="method"][value="print"]'); return { click: async () => { state.clicks++; if (state.handler) await state.handler(route); } }; },
    // The RED baseline presents the real response but has no download event, just like a viewer navigation.
    waitForEvent: async event => { assert.equal(event, 'download'); throw new Error('No download event for the native inline PDF'); },
    context: () => ({ waitForEvent: async event => { assert.equal(event, 'response'); return response; } }),
  };
  return { page, route, response, request, state, bytes };
}

async function microtasks() { for (let i = 0; i < 20; i++) await Promise.resolve(); }

test('native inline Print clicks once and fulfills the exact original response without a download or replay', async () => {
  const f = fixture(), result = await captureBpmhPrint(f.page, { patient, saved });
  assert.equal(f.state.clicks, 1); assert.equal(f.state.fetches, 1); assert.equal(f.state.aborts, 0);
  assert.equal(f.state.disposals, 1); assert.equal(f.state.removed, true);
  assert.equal(result.bytes, f.bytes); assert.equal(result.status, 200);
  assert.equal(f.state.fulfilled[0].response, f.response); assert.equal(f.state.fulfilled[0].body, f.bytes);
  assertBpmhPdf(result, { note, instruction });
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
    const fields = new URLSearchParams({ method: 'print', 'form.demographicNo': patient, 'form.formId': saved }); fields.set(key, value);
    const f = fixture({ fields: fields.toString() });
    await assert.rejects(captureBpmhPrint(f.page, { patient, saved }), /Print submitted a different/);
    assert.equal(f.state.fetches, 0); assert.equal(f.state.aborts, 1); assert(f.state.removed);
  });
}

test('a duplicate identity or a non-POST request is never forwarded', async () => {
  for (const options of [{ fields: `method=print&form.demographicNo=${patient}&form.formId=${saved}&form.formId=38` }, { method: 'GET' }]) {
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

for (const [label, change] of [['HTTP 500', { status: 500 }], ['login redirect', { status: 302 }],
  ['HTML response', { type: 'text/html' }], ['lookalike MIME', { type: 'application/pdf-error' }]]) {
  test(`${label} remains a failure even when it carries complete PDF bytes`, async () => {
    const f = fixture(change), result = await captureBpmhPrint(f.page, { patient, saved });
    assert.throws(() => assertBpmhPdf(result, { note, instruction }), /Print answered HTTP/);
    assert.equal(result.status, change.status || 200); assert(f.state.removed);
  });
}

test('HTML masquerading as PDF and a truncated PDF fail before content is trusted', () => {
  for (const bytes of [Buffer.from('<html>login</html>'), pdf().subarray(0, pdf().length - 12)]) {
    assert.throws(() => assertBpmhPdf({ status: 200, headers: { 'content-type': 'application/pdf' }, bytes }, { note, instruction }), /not a PDF|truncated/);
  }
});

test('Poppler must extract every character of both saved fields, including their suffixes', () => {
  for (const [lines, missing] of [[[note, instruction.slice(0, -5)], /drug instruction/], [[note.slice(0, -5), instruction], /saved note/],
    [[note], /drug instruction/], [[instruction], /saved note/]]) {
    assert.throws(() => assertBpmhPdf({ status: 200, headers: { 'content-type': 'application/pdf' }, bytes: pdf(lines) }, { note, instruction }), missing);
  }
  assertBpmhPdf({ status: 200, headers: { 'content-type': 'application/pdf; charset=binary' }, bytes: pdf([note.slice(0, 25), note.slice(25), instruction]) }, { note, instruction });
});

test('extractable text in the old fixed field is not proof of a readable continuation', () => {
  const bytes = pdf([note, instruction], { continuation: false });
  assert.throws(() => assertBpmhPdf({ status: 200, headers: { 'content-type': 'application/pdf' }, bytes }, { note, instruction }), /no readable instruction continuation/);
});

test('a complete instruction drawn in tiny continuation text remains a failure', () => {
  const bytes = pdf([note, instruction], { fontSize: 6 });
  assert.throws(() => assertBpmhPdf({ status: 200, headers: { 'content-type': 'application/pdf' }, bytes }, { note, instruction }), /smaller than readable/);
});

test('a continuation outside its visible margins is refused', () => {
  const bytes = pdf([note, instruction], { xPosition: 34 });
  assert.throws(() => assertBpmhPdf({ status: 200, headers: { 'content-type': 'application/pdf' }, bytes }, { note, instruction }), /outside its visible margins/);
});

test('actual Print step accepts a native inline response and checks both saved PDF fields', async () => {
  const source = fs.readFileSync(process.env.BPMH_CHECK_SOURCE || path.join(__dirname, 'bpmh-form-playwright-checks.js'), 'utf8');
  const start = source.indexOf("  await s.step('Print answers a PDF of the saved form', async () => {");
  const end = source.indexOf("\n  await s.step('GET and HEAD carrying the save", start);
  assert(start > 0 && end > start);
  for (const bytes of [pdf(), pdf([note]), pdf([instruction])]) {
    const f = fixture({ bytes }), cleanups = [];
    const directory = x.scratchDir(); cleanups.push(() => fs.rmSync(directory, { recursive: true, force: true }));
    const sandbox = { h, x, form: f.page, patient, saved, note, instruction, medicationText: [], captureBpmhPrint, assertBpmhPdf, retainBpmhPdf, require,
      process: { env: {DOCUMENT_DIR: directory} }, console: { log() {} },
      sql: { value: () => '1' }, s: { config: { screenshotDir: directory }, step: async (_, body) => body(), cleanup: cleanup => cleanups.push(cleanup) } };
    try {
      const work = vm.runInNewContext(`(async () => { ${source.slice(start, end)} })()`, sandbox);
      if (bytes.equals(pdf())) {
        fs.writeFileSync(path.join(directory, 'history_bpmh_999_bpmh_template_marked.pdf'), '');
        await work;
        assert.equal(f.state.clicks, 1);
        assert.equal(f.state.fetches, 1);
        sandbox.process.env.DOCUMENT_DIR = path.join(directory, 'missing');
        await assert.rejects(vm.runInNewContext('(async () => { ' + source.slice(start, end) + ' })()', sandbox), {code: 'ENOENT'});
        sandbox.process.env.DOCUMENT_DIR = directory;
        fs.writeFileSync(path.join(directory, 'history_bpmh_123_bpmh_template_marked.pdf'), '');
        await assert.rejects(vm.runInNewContext(`(async () => { ${source.slice(start, end)} })()`, sandbox), /left its stamped PDF/);
      }
      else {
        await assert.rejects(work, /printed PDF lost/);
        assert.deepEqual(fs.readFileSync(path.join(directory, 'bpmh-native-print.pdf')), bytes);
        assert(fs.readdirSync(directory).some(name => name.endsWith('.png')));
        assert(fs.existsSync(path.join(directory, 'bpmh-native-print.xml')));
      }
    } finally { for (const cleanup of cleanups.reverse()) cleanup(); }
  }
});

test('artifact retention failure cannot replace the original missing-instruction failure', async () => {
  const source = fs.readFileSync(path.join(__dirname, 'bpmh-form-playwright-checks.js'), 'utf8');
  const start = source.indexOf("  await s.step('Print answers a PDF of the saved form', async () => {");
  const end = source.indexOf("\n  await s.step('GET and HEAD carrying the save", start);
  const f = fixture({ bytes: pdf([note]) }), artifactFailure = new Error('renderer failed');
  const sandbox = { h, x, form: f.page, patient, saved, note, instruction, medicationText: [], captureBpmhPrint, assertBpmhPdf,
    retainBpmhPdf: () => { throw artifactFailure; }, require, process: { env: {} },
    sql: { value: () => '1' }, s: { config: { screenshotDir: '/tmp' }, step: async (_, body) => body() } };
  const work = vm.runInNewContext(`(async () => { ${source.slice(start, end)} })()`, sandbox);
  await assert.rejects(work, error => error.errors?.[0].message.includes('saved drug instruction') && error.errors[1] === artifactFailure);
});

test('formBPMH reuses freed draft indices <= 255 and blocks submit when Struts collection limit is exceeded', () => {
  const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/form/pharmaForms/formBPMH.jsp'), 'utf8');
  const start = jsp.indexOf("const rows = document.getElementById('bpmhMedicationRows');");
  const end = jsp.indexOf('$("#editFamilyDr").click(', start);
  assert.ok(start > 0 && end > start);

  const rowEntries = [];
  for (let i = 0; i <= 255; i++) {
    rowEntries.push({
      fields: [{ name: `form.drugs[${i}].what`, validity: '', attrs: {},
        setAttribute(k, v) { this.attrs[k] = v; }, removeAttribute(k) { delete this.attrs[k]; },
        setCustomValidity(m) { this.validity = m; }, reportValidity() { this.reported = true; }, focus() {} }],
    });
  }
  const listeners = {};
  const formListeners = {};
  const add = { disabled: false, addEventListener(ev, fn) { listeners[`add:${ev}`] = fn; } };
  const bpmhForm = { addEventListener(ev, fn) { formListeners[ev] = fn; } };
  const rows = {
    dataset: {rowLimitMessage: 'Translated medication row limit'},
    closest: sel => (sel === 'form' ? bpmhForm : null),
    addEventListener(ev, fn) { listeners[`rows:${ev}`] = fn; },
    append(fragment) { rowEntries.push(fragment); },
    querySelectorAll(sel) {
      const allFields = rowEntries.flatMap(r => r.fields);
      if (sel === '[name^="form.drugs["]') return allFields.filter(f => f.name.startsWith('form.drugs['));
      if (sel === '[data-bpmh-limit-invalid]') return allFields.filter(f => f.attrs['data-bpmh-limit-invalid']);
      return [];
    },
    querySelector(sel) {
      const entry = rowEntries.find(r => r.fields.some(f => '[name="' + f.name + '"]' === sel));
      return entry ? {closest: () => ({querySelector: () => entry.fields.find(f => f.type !== 'hidden')})} : null;
    },
  };
  const template = {
    content: {
      cloneNode() {
        const id = {name: '', type: 'hidden', dataset: {medicationField: 'id'}, attrs: {}};
        const index = {name: 'bpmhRowIndex', type: 'hidden', attrs: {}};
        const name = {name: 'bpmhReportedMedication', attrs: {}, focus() { this.focused = true; }};
        const fields = [id, index, name, {name: 'bpmhReportedUse', attrs: {}}, {name: 'bpmhInstruction', attrs: {}}];
        return {fields, querySelectorAll: () => [id],
          querySelector: sel => fields.find(f => '[name="' + f.name + '"]' === sel)};
      },
    },
  };
  vm.runInNewContext(jsp.slice(start, end), {
    document: { getElementById: id => ({ bpmhMedicationRows: rows, bpmhAddReportedMedication: add, bpmhReportedMedicationTemplate: template }[id]) },
  });

  assert.equal(add.disabled, true, 'all 256 slots 0..255 are full');
  // Remove slot 42 and confirm the next added row reuses index 42 instead of overflowing to 256
  const removed = rowEntries[42];
  listeners['rows:click']({ target: { closest: sel => (sel === '[data-remove-reported-medication]' ? { closest: () => ({ remove() { rowEntries.splice(rowEntries.indexOf(removed), 1); } }) } : null) } });
  assert.equal(add.disabled, false);
  listeners['add:click']();
  assert.deepEqual(rowEntries.at(-1).fields.map(field => field.name),
    ['form.drugs[42].id', 'bpmhRowIndex', 'bpmhReportedMedication', 'bpmhReportedUse', 'bpmhInstruction']);
  assert.equal(rowEntries.at(-1).fields[1].value, 42);
  assert.equal(add.disabled, true);
  formListeners.submit({ preventDefault() { assert.fail('A full form with valid slots must submit'); } });

  // Server-loaded row > 255 blocks submit and preserves typed input via reportValidity
  const overflowField = { name: 'bpmhInstruction', validity: '', attrs: {},
    setAttribute(k, v) { this.attrs[k] = v; }, removeAttribute(k) { delete this.attrs[k]; },
    setCustomValidity(m) { this.validity = m; }, reportValidity() { this.reported = true; } };
  rowEntries.push({ fields: [{name: "form.drugs[256].id", type: "hidden", attrs: {}}, overflowField] });
  let prevented = false;
  formListeners.submit({ preventDefault() { prevented = true; } });
  assert.equal(prevented, true);
  assert.equal(overflowField.validity, rows.dataset.rowLimitMessage);
  assert.equal(overflowField.reported, true);
});
