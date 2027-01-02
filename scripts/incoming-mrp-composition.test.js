/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Affero General Public License, either version 3 or
 * (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
'use strict';
// Execute the actual caller and both unchanged helpers against shared state.
// No application, MySQL or network calls; only owned temporary queue files.
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const os = require('node:os');
const vm = require('node:vm');
const {createRequire} = require('node:module');
const scripts = __dirname;
const nativeRequire = createRequire(path.join(scripts, 'incoming-docs-delete-pdf-mrp-playwright-checks.js'));
const original = path.join(scripts, 'incoming-docs-delete-pdf-mrp-playwright-checks.js');
const candidate = process.env.COMPOSITION_CALLER || original;

// Reuse the existing program test's keyed row/digest simulation, adding the
// provider predicate it intentionally did not need for its standalone tests.
function environment(options = {}) {
  const source = path.join(scripts, 'incoming-filing-program-fixture.test.js');
  const programRequire = createRequire(source);
  const module = {exports: {}};
  vm.runInNewContext(fs.readFileSync(source, 'utf8') + '\nmodule.exports={fixture};', {
    module, require: name => name === 'node:test' ? () => {} : programRequire(name),
  }, {filename: source});
  const f = module.exports.fixture();
  const state = {mrp: f.session.provider, exists: false, fingerprint: 'a'.repeat(64), owned: true};
  const events = [];
  const {sql} = f.session;
  const value = sql.value.bind(sql), rows = sql.rows.bind(sql), execute = sql.execute.bind(sql);
  const patientMatches = query => {
    const provider = /AND provider_no='([^']+)'/.exec(query)?.[1];
    return state.owned && (!provider || provider === state.mrp);
  };
  sql.rows = query => {
    if (query.includes("TABLE_NAME='provider'")) return [['provider_no'], ['last_name'], ['first_name'], ['lastUpdateUser']];
    if (query.startsWith('SELECT document_no,docfilename')) return [];
    return rows(query);
  };
  sql.value = query => {
    if (query.startsWith('SELECT provider_no FROM demographic')) return state.owned ? state.mrp : '';
    if (query.startsWith('SELECT COUNT(*) FROM demographic')) return patientMatches(query) ? '1' : '0';
    if (query.startsWith('SELECT (SELECT COUNT(*) FROM provider')) return '0';
    if (query.startsWith('SELECT (SELECT COUNT(*) FROM demographic')) return '0';
    if (query.startsWith('SELECT COUNT(*) FROM incomingLabRules')) return '0';
    if (query.startsWith('SELECT COUNT(*) FROM provider')) return state.exists ? '1' : '0';
    if (query.startsWith('SELECT SHA2(JSON_ARRAY') && query.includes('FROM provider WHERE')) return state.exists ? state.fingerprint : '';
    return value(query);
  };
  sql.execute = query => {
    if (query.startsWith('INSERT INTO provider')) {
      events.push('mrp-insert'); state.exists = true;
      state.number = /VALUES \('([0-9]+)'/.exec(query)[1];
      if (options.lostMrpInsertReply) throw new Error('lost MRP INSERT acknowledgement');
      return;
    }
    if (query.startsWith('UPDATE demographic')) {
      state.mrp = /SET provider_no='([0-9]+)'/.exec(query)[1];
      events.push(state.mrp === f.session.provider ? 'mrp-restored' : 'mrp-assigned');
      return;
    }
    if (query.startsWith('DELETE FROM provider')) {events.push('mrp-deleted');state.exists = false;return;}
    if (query.startsWith('DELETE FROM `admission`')) {
      assert.equal(state.mrp, f.session.provider, 'Program deletion must see restored login provider');
      events.push('admission-deleted');
    }
    execute(query);
  };
  const temp = fs.mkdtempSync(path.join(os.tmpdir(), 'incoming-composition-'));
  fs.mkdirSync(path.join(temp, '1', 'File'), {recursive: true});
  f.session.schedule = {locator: () => ({first: () => ({})})};
  const sentinel = new Error('intentional offline stop before first UI call');
  const callerModule = {exports: {}};
  const scopedRequire = name => {
    if (name === './lib/playwright-ui') return {clickOpensPopupOrNavigates: async () => {events.push('first-ui');throw sentinel;}};
    if (name === './incoming-pdf-extraction-playwright-checks') return {fixturePdf: text => Buffer.from('%PDF-synthetic-' + text)};
    return nativeRequire(name);
  };
  vm.runInNewContext(fs.readFileSync(candidate, 'utf8'), {module: callerModule, require: scopedRequire,
    Buffer, console, process: {env: {INCOMINGDOCUMENT_DIR: temp, DOCUMENT_DIR: temp}}}, {filename: candidate});
  return {...f, state, events, sentinel, temp, workflow: callerModule.exports.workflow,
    dispose() {fs.rmSync(temp, {recursive: true, force: true});},
    cleanup() {const failures = [];for (const fn of [...f.callbacks].reverse()) try {fn();} catch (e) {failures.push(e);}return failures;}};
}

test('actual caller composes login-provider admission with isolated MRP then unwinds filing, MRP and program', async () => {
  const f = environment();
  try {
    await assert.rejects(f.workflow(f.session), error => error === f.sentinel);
    assert.equal(f.tables.admission.length, 1);
    assert.equal(f.tables.admission[0].provider_no, f.session.provider);
    assert.equal(f.state.mrp, f.state.number);assert.notEqual(f.state.mrp, f.session.provider);
    assert.equal(fs.readdirSync(path.join(f.temp, '1', 'File')).length, 3);
    assert.deepEqual(f.cleanup(), []);
    assert.equal(fs.readdirSync(path.join(f.temp, '1', 'File')).length, 0);
    assert.equal(f.state.mrp, f.session.provider);assert.equal(f.state.exists, false);
    assert.equal(f.tables.admission.length, 0);
    assert(f.events.indexOf('mrp-restored') < f.events.indexOf('admission-deleted'));
  } finally {f.dispose();}
});

test('lost isolated-MRP INSERT reply still removes only owned provider after program registration', async () => {
  const f = environment({lostMrpInsertReply: true});
  try {
    await assert.rejects(f.workflow(f.session), /lost MRP INSERT/);
    assert.equal(f.tables.admission.length, 1);assert.equal(f.state.mrp, f.session.provider);
    assert.equal(fs.readdirSync(path.join(f.temp, '1', 'File')).length, 0);
    assert.deepEqual(f.cleanup(), []);assert.equal(f.state.exists, false);
    assert.equal(f.tables.admission.length, 0);
  } finally {f.dispose();}
});

test('changed patient ownership refuses both cleanup domains and retains child identities', async () => {
  const f = environment();
  try {
    await assert.rejects(f.workflow(f.session), error => error === f.sentinel);
    f.state.owned = false;
    const writes = f.writes.length, failures = f.cleanup();
    assert.equal(failures.length, 3);assert.equal(f.writes.length, writes);
    assert.equal(f.state.exists, true);assert.equal(f.tables.admission.length, 1);
  } finally {f.dispose();}
});

test('changed owned provider fingerprint blocks MRP deletion and dependent program cleanup', async () => {
  const f = environment();
  try {
    await assert.rejects(f.workflow(f.session), error => error === f.sentinel);
    f.state.fingerprint = 'b'.repeat(64);
    const failures = f.cleanup();assert.equal(failures.length, 2);
    assert.equal(f.state.exists, true);assert.equal(f.state.mrp, f.state.number);
    assert.equal(f.tables.admission.length, 1);
    assert.equal(f.events.includes('mrp-deleted'), false);assert.equal(f.events.includes('admission-deleted'), false);
  } finally {f.dispose();}
});

// The pages' own scripts, against a DOM that holds only what they touch. The most responsible
// provider (MRP) on the list belongs to the chosen patient; a provider picked by hand does not.
const webapp = path.join(scripts, '../src/main/webapp');
const read = file => fs.readFileSync(path.join(webapp, file), 'utf8');
const incomingDocs = read('WEB-INF/jsp/documentManager/incomingDocs.jsp');
const incomingDocsJs = read('js/documentManager/incomingDocs.js');
const patientA = {demographicNo: '1', name: 'FAKE, Adam', providerNo: '101', providerName: 'FAKE, Doctor A'};
const patientB = {demographicNo: '2', name: 'FAKE, Beth', providerNo: '102', providerName: 'FAKE, Doctor B'};
const patientC = {demographicNo: '3', name: 'FAKE, Carl', providerNo: '', providerName: ''};

function pageDocument() {
  const byId = new Map();
  function node(id) {
    const item = {id, value: '', children: [], dataset: {}, style: {}, parentNode: null, listeners: {},
      addEventListener(name, fn) {this.listeners[name] = fn;}, setAttribute(name, value) {this[name] = value;}, removeAttribute() {}, getAttribute: () => '',
      appendChild(child) {child.parentNode = this; this.children.push(child); return child;},
      remove() {this.parentNode.children = this.parentNode.children.filter(child => child !== this); this.parentNode = null;},
      replaceChildren() {this.children = [];}, closest: () => null,
      get lastElementChild() {return this.children.at(-1) || null;},
      querySelectorAll(selector) {
        const [, name] = /^\[data-([a-z]+)\]$/.exec(selector);
        return this.children.filter(child => name in child.dataset);
      }};
    if (id) byId.set(id, item);
    return item;
  }
  return {node, getElementById: id => byId.get(id) || null, createElement: () => node(), createTextNode: text => ({textContent: text})};
}
const flaggedOn = list => list.children.map(row => row.children.find(child => child.name === 'flagproviders').value);

/** One function of incomingDocs.js, with its brace body matched. */
function pageFunction(name) {
  const start = incomingDocsJs.indexOf(`function ${name}(`);
  if (start < 0) return '';
  let depth = 0, end = incomingDocsJs.indexOf('{', start);
  do {depth += {'{': 1, '}': -1}[incomingDocsJs[end++]] || 0;} while (depth);
  return incomingDocsJs.slice(start, end);
}

function incomingPage(folder) {
  const document = pageDocument(), alerts = [], callbacks = {};
  for (const id of ['demofind', 'MRPNo', 'MRPName', 'autocompletedemo', 'save', 'save-disabled-help', 'providerList', 'provfind', 'autocompleteprov', 'autocomplete_choices']) document.node(id);
  document.getElementById('demofind').value = '-1';
  document.PdfInfoForm = {pdfDir: {value: folder}};
  const context = vm.createContext({
    document, selectedDemos: [],
    settings: {contextPath: ''},
    msgs: {noMrp: 'dms.incomingDocs.noMRP', selectDemographicFirst: 'dms.incomingDocs.selectPatientFirst',
      saveDisabledHelp: 'dms.incomingDocs.saveDisabledHelp'},
    alert: text => alerts.push(text),
    initDemographicAutocomplete: (input, root, fn) => {callbacks.patient = fn;},
    initProviderAutocomplete: (input, root, fn) => {callbacks.provider = fn;},
  });
  const names = [...incomingDocsJs.matchAll(/^ +function (\w*(?:MRP|Patient|flagprovider|SaveTooltip))\(/gm)].map(match => match[1]);
  vm.runInContext(names.map(pageFunction).join('\n'), context);
  const start = incomingDocsJs.indexOf('initProviderAutocomplete("#autocompleteprov"');
  vm.runInContext(incomingDocsJs.slice(start, incomingDocsJs.indexOf('showPageImg(', start)), context);
  assert.match(incomingDocs, /data-on-click="documentManager\.incomingDocs\.choosePatient"/);
  return {alerts, field: id => document.getElementById(id).value, flagged: () => flaggedOn(document.getElementById('providerList')),
    search(patient) {callbacks.patient(patient.demographicNo, patient.name, '2000-01-01', 'AC', patient);},
    pickProvider(number) {callbacks.provider(number, 'FAKE', 'Picked');},
    pressMRP() {vm.runInContext('addMRP()', context);},
    recent(patient) {
      context.choosePatient(patient.demographicNo, patient.name, patient.providerNo, patient.providerName);
    }};
}

for (const choose of ['search', 'recent']) {
  test(`Incoming Docs: a new patient chosen by ${choose} replaces only the previous patient's MRP`, () => {
    const page = incomingPage('Fax');
    page.search(patientA);
    page.pickProvider('900');
    assert.deepEqual(page.flagged(), ['101', '900']);
    page[choose](patientB);
    assert.equal(page.field('demofind'), '2');
    assert.deepEqual(page.flagged(), ['900', '102']);
    page[choose](patientC);
    assert.deepEqual(page.flagged(), ['900']);
    assert.equal(page.field('MRPNo') + page.field('MRPName'), '');
    page.pressMRP();
    assert.deepEqual(page.flagged(), ['900']);
    assert.deepEqual(page.alerts, ['dms.incomingDocs.noMRP']);
  });

  test(`Incoming Docs: in the File folder a patient chosen by ${choose} flags nobody until MRP is pressed`, () => {
    const page = incomingPage('File');
    page[choose](patientA);
    assert.deepEqual(page.flagged(), []);
    page.pressMRP();
    page.pickProvider('101');
    assert.deepEqual(page.flagged(), ['101', '101']);
    page[choose](patientA);
    assert.deepEqual(page.flagged(), ['101', '101'], 'the same patient again changes nothing');
    page[choose](patientB);
    assert.deepEqual(page.flagged(), ['101'], 'a hand-picked provider stays, whoever it is');
    page.pressMRP();
    assert.deepEqual(page.flagged(), ['101', '102']);
  });
}

for (const [host, file] of [['Inbox', 'share/javascript/oscarMDSIndex.js'], ['Pending Docs', 'js/mds/documentsInQueues.js']]) {
  test(`${host} document viewer: another patient replaces only the previous patient's MRP`, async () => {
    const document = pageDocument();
    for (const id of ['autocompletedemo7', 'autocomplete_choices7', 'providerList7']) document.node(id);
    const input = document.getElementById('autocompletedemo7'), list = document.getElementById('providerList7');
    input.form = {dataset: {}, elements: {demog: {value: '-1'}, demofindName: {value: ''}}};
    document.activeElement = input;
    let found;
    const context = vm.createContext({document, URLSearchParams, AbortController, console, getCsrfToken: () => 'token',
      $: id => document.getElementById(id), fetch: async () => ({ok: true, json: async () => found})});
    vm.runInContext(read('documentManager/showDocument.js'), context);
    const source = read(file), sliceFn = name => {
      const fnStart = source.indexOf(`function ${name}(`);
      if (fnStart < 0) return '';
      const indent = /( *)$/.exec(source.slice(0, fnStart))[1];
      const fnEnd = source.indexOf('\n' + indent + '}', fnStart);
      assert.ok(fnEnd > fnStart, `Closing brace for function ${name} not found in ${file}`);
      return source.slice(fnStart, fnEnd) + '\n' + indent + '}\n';
    };
    const addDocSource = sliceFn('addDocToList');
    assert.ok(addDocSource, `function addDocToList not found in ${file}`);
    vm.runInContext(sliceFn('byId') + addDocSource, context);
    vm.runInContext("setupDemoAutoCompletion('7', '/carlos')", context);
    async function choose(patient) {
      found = [{label: patient.name, value: patient.demographicNo, formattedName: patient.name, providerNo: patient.providerNo, provider: patient.providerName}];
      input.value = patient.name;
      await input.listeners.input();
      document.getElementById('autocomplete_choices7').children[0].listeners.mousedown({preventDefault() {}});
      assert.equal(input.form.elements.demog.value, patient.demographicNo);
    }
    await choose(patientA);
    vm.runInContext("addDocToList('900', 'FAKE, Picked', '7')", context);
    assert.deepEqual(flaggedOn(list), ['101', '900']);
    await choose(patientB);
    assert.deepEqual(flaggedOn(list), ['900', '102']);
    await choose(patientC);
    assert.deepEqual(flaggedOn(list), ['900']);
  });
}
