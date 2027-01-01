/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const test = require('node:test');
const vm = require('node:vm');
const source = fs.readFileSync('src/main/webapp/share/javascript/oscarMDSIndex.js', 'utf8');

function load() {
  let channel;
  const panels = { DemoTable42: { style: { backgroundColor: 'yellow' } },
    DemoTable43: { style: { backgroundColor: 'yellow' } } };
  const context = {
    contextpath: '/carlos',
    document: { getElementById: id => panels[id] },
    BroadcastChannel: class {
      constructor(name) { this.name = name; channel = this; }
    },
  };
  vm.runInNewContext(source, context);
  // This fixture isolates notification dispatch; the real refresh is exercised against
  // standalone and inline server-rendered panels by the lab patient-link browser workflow.
  context.refreshMatchedLabPanel = (id, panel) => { panel.style.backgroundColor = '#FFF'; };
  assert.equal(channel.name, 'lab-patient-match-/carlos');
  return { panels, channel };
}

test('shared lab script updates the matching panel without an opener or standalone callback', () => {
  const { panels, channel } = load();
  channel.onmessage({ data: { type: 'patient-matched', labType: 'HL7', labNo: '42' } });
  assert.equal(panels.DemoTable42.style.backgroundColor, '#FFF');
  assert.equal(panels.DemoTable43.style.backgroundColor, 'yellow');
});

test('shared lab listener ignores other report types, unknown panels, and malformed messages', () => {
  const { panels, channel } = load();
  for (const data of [null, {}, { type: 'other', labType: 'HL7', labNo: '42' },
    { type: 'patient-matched', labType: 'HRM', labNo: '42' },
    { type: 'patient-matched', labType: 'HL7', labNo: '42x' },
    { type: 'patient-matched', labType: 'HL7', labNo: 42 },
    { type: 'patient-matched', labType: 'HL7', labNo: '99' }]) channel.onmessage({ data });
  assert.equal(panels.DemoTable42.style.backgroundColor, 'yellow');
  assert.equal(panels.DemoTable43.style.backgroundColor, 'yellow');
});

test('shared lab script loads when BroadcastChannel is unavailable', () => {
  assert.doesNotThrow(() => vm.runInNewContext(source, { contextpath: '/carlos' }));
});

test('shared lab script remains usable when channel construction is blocked', () => {
  const warnings = [];
  assert.doesNotThrow(() => vm.runInNewContext(source, {
    contextpath: '/carlos',
    BroadcastChannel: class { constructor() { throw new Error('unavailable'); } },
    console: { warn: message => warnings.push(message) },
  }));
  assert.equal(warnings.length, 1);
});

const carlosPageJs = fs.readFileSync('src/main/webapp/js/carlosPage.js', 'utf8');
const searchPage = fs.readFileSync('src/main/webapp/WEB-INF/jsp/oscarMDS/PatientSearch.jsp', 'utf8');
const patientSearchJs = fs.readFileSync('src/main/webapp/js/mds/patientSearch.js', 'utf8');
assert.match(searchPage, /data-start="mds\.patientSearch"/);
assert.match(searchPage, /<carlos:script src="\/js\/mds\/patientSearch\.js"/);

function loadPatientSearch({ dataset = {}, fetch, close, BroadcastChannel, console } = {}) {
  const starters = new Map();
  const actions = new Map();
  const elements = dataset._elements || {};
  const win = {
    opener: null,
    location: { origin: 'https://example.test' },
    resizeTo() {},
    close: close || (() => {}),
    CarlosCsrf: { token: async () => 'fixture-token' },
    URL,
    URLSearchParams,
    FormData: class {},
    File: class {},
    Blob: class {},
    Element: class {},
    performance: { getEntriesByType: () => [] },
    fetch,
    console: console || { warn() {}, error() {} },
    document: {
      readyState: 'loading',
      addEventListener() {},
      getElementById: id => elements[id] || null,
    },
  };
  win.parent = win;
  win.window = win;
  if (BroadcastChannel) win.BroadcastChannel = BroadcastChannel;
  vm.createContext(win);
  vm.runInContext(carlosPageJs, win);
  const realCarlosPage = win.carlosPage;
  win.carlosPage = {
    ...realCarlosPage,
    start(name, fn) { starters.set(name, fn); },
    on(type, handlers) {
      for (const [name, fn] of Object.entries(handlers)) actions.set(`${type}:${name}`, fn);
    },
  };
  vm.runInContext(patientSearchJs, win);
  const { _elements, ...rootDataset } = dataset;
  starters.get('mds.patientSearch')({ dataset: rootDataset });
  return {
    selectPatient: async demoNo => {
      actions.get('click:mds.patientSearch.select')(
        { tagName: 'BUTTON', dataset: { demoNo } },
        { stopPropagation() {} },
      );
      for (let i = 0; i < 6; i++) await new Promise(setImmediate);
    },
  };
}

test('a stale patient match displays the assignment conflict and keeps the form open', async () => {
  const notice = { hidden: true, scrollIntoView() {} };
  const message = { textContent: '' };
  let closed = false;
  let sent;
  const app = loadPatientSearch({
    dataset: {
      _elements: { patientMatchError: notice, patientMatchErrorMessage: message },
      contextPath: '/carlos',
      matchUrl: '/carlos/oscarMDS/PatientMatch',
      labNo: '42',
      labType: 'HL7',
      assignmentRevision: 'opened-revision',
      assignmentConflict: 'Reopen the report to review the assignment.',
    },
    close() { closed = true; },
    fetch: async (url, options) => {
      sent = new URLSearchParams(options.body);
      return { ok: false, status: 409, redirected: false, url: `https://example.test${url}` };
    },
  });
  await app.selectPatient('100');
  assert.equal(sent.get('assignmentRevision'), 'opened-revision');
  assert.equal(notice.hidden, false);
  assert.equal(message.textContent, 'Reopen the report to review the assignment.');
  assert.equal(closed, false);
});

for (const failure of ['none', 'constructor', 'post']) {
  test(`saved match consumes confirmation and closes despite ${failure} notification failure`, async () => {
    let consumed = false;
    let closed = false;
    const warnings = [];
    const errors = [];
    const messages = [];
    const app = loadPatientSearch({
      dataset: {
        contextPath: '/carlos',
        matchUrl: '/carlos/oscarMDS/PatientMatch',
        labNo: '42',
        labType: 'HL7',
      },
      close() { assert.equal(consumed, true); closed = true; },
      fetch: async (url) => ({
        ok: true,
        status: 200,
        redirected: false,
        url: `https://example.test${url}`,
        async json() { await Promise.resolve(); consumed = true; return { success: true }; },
      }),
      console: { warn: message => warnings.push(message), error: message => errors.push(message) },
      BroadcastChannel: class {
        constructor(name) {
          this.name = name;
          if (name.startsWith('lab-patient-match-') && failure === 'constructor') throw new Error('unavailable');
        }
        postMessage(message) {
          if (this.name.startsWith('lab-patient-match-') && failure === 'post') throw new Error('unavailable');
          messages.push([this.name, message]);
        }
        close() { }
      },
    });
    await app.selectPatient('100');
    assert.equal(closed, true);
    assert.deepEqual(errors, []);
    assert.equal(warnings.length, failure === 'none' ? 0 : 1);
    assert.ok(messages.some(([name, message]) => name === 'inboxhub-refresh' && message === 'refresh'));
  });
}

test('legacy MDS report reloads only for its own successful MDS match', () => {
  const jsp = fs.readFileSync('src/main/webapp/WEB-INF/jsp/oscarMDS/SegmentDisplay.jsp', 'utf8');
  assert.match(jsp, /data-start="mds\.segmentDisplay"/);
  assert.match(jsp, /<carlos:script src="\/js\/mds\/segmentDisplay\.js"/);
  const segmentDisplayJs = fs.readFileSync('src/main/webapp/js/mds/segmentDisplay.js', 'utf8');
  let channel;
  let reloads = 0;
  let closed = false;
  let starter;
  vm.runInNewContext(segmentDisplayJs, {
    BroadcastChannel: class { constructor(name) { this.name = name; channel = this; } close() { closed = true; } },
    window: { location: { reload() { reloads++; } } },
    console: { warn() {} },
    carlosPage: {
      start(name, fn) { if (name === 'mds.segmentDisplay') starter = fn; },
      on() {},
    },
  });
  starter({ dataset: { contextPath: '/carlos', segmentId: '42', commentPrompt: '' } });
  assert.equal(channel.name, 'lab-patient-match-/carlos');
  for (const data of [null, {}, { type: 'patient-matched', labType: 'HL7', labNo: '42' },
    { type: 'patient-matched', labType: 'MDS', labNo: '43' }]) channel.onmessage({ data });
  assert.equal(reloads, 0);
  channel.onmessage({ data: { type: 'patient-matched', labType: 'MDS', labNo: '42' } });
  assert.equal(reloads, 1);
  assert.equal(closed, true);
});
