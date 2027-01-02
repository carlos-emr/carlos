/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * The notice a confirmed lab unlink leaves for the reloaded lab page (#6214): unlink archives the
 * readings the report filed to the chart, the page reloads, and the reloaded page tells the
 * clinician once, in a Bootstrap alert that closes itself after the window has had focus for a
 * while. Runs the page's unlink script from js/lab/labDisplay.js with js/carlosPage.js against a minimal DOM.
 */
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');

const jsp = fs.readFileSync('src/main/webapp/WEB-INF/jsp/lab/CA/ALL/labDisplay.jsp', 'utf8');
const carlosPageJs = fs.readFileSync('src/main/webapp/js/carlosPage.js', 'utf8');
const labDisplayJs = fs.readFileSync('src/main/webapp/js/lab/labDisplay.js', 'utf8');
const assemblerJava = fs.readFileSync(
  'src/main/java/io/github/carlos_emr/carlos/lab/pageUtil/LabDisplayViewModelAssembler.java', 'utf8');
assert.match(jsp, /<carlos:script src="\/js\/lab\/labDisplay\.js"/);
const TEMPLATE = 'Synthetic unlink notice. Readings archived: {0}';
const CLOSE_LABEL = 'Synthetic close';
const KEY = 'carlos.lab.unlinkArchivedNotice';

function element(tag) {
  const listeners = {};
  return {
    tagName: tag.toUpperCase(), className: '', type: '', textContent: '', style: {}, attributes: {}, children: [],
    parent: null, isConnected: false,
    setAttribute(name, value) { this.attributes[name] = String(value); },
    appendChild(child) { this.children.push(child); child.parent = this; return child; },
    insertBefore(child) {
      this.children.unshift(child);
      child.parent = this;
      child.isConnected = true;
      return child;
    },
    scrollIntoView() { this.scrolledIntoView = true; },
    addEventListener(type, handler) { (listeners[type] = listeners[type] || []).push(handler); },
    click() { (listeners.click || []).forEach(handler => handler()); },
    remove() {
      if (this.parent) this.parent.children = this.parent.children.filter(child => child !== this);
      this.parent = null;
      this.isConnected = false;
    }
  };
}

function fixture({kept, storage = 'working', focused = true, bootstrap = false, answer, reportNumbers = [17]} = {}) {
  const store = new Map();
  if (kept !== undefined) store.set(KEY, typeof kept === 'string' ? kept : JSON.stringify(kept));
  const timers = new Map();
  let nextTimer = 1;
  const windowListeners = {focus: [], blur: []};
  const body = element('body');
  body.isConnected = true;
  const reports = new Map(reportNumbers.map(number => [`lab_${number}`, body.appendChild(element('div'))]));
  const closedByBootstrap = [];
  const alerts = [];
  const prompts = [];
  let promptAnswer = 'synthetic reason';
  let reloads = 0;
  const settings = {
    contextPath: '/carlos',
    providerNo: '101',
    segmentId: '17',
    inWindow: false,
    matchOnLoad: false,
    unlinkUrl: '/carlos/lab/CA/ALL/UnlinkDemographic',
    labConfigs: [],
    messages: {
      unlink: 'Reason?',
      unlinkArchived: TEMPLATE,
      unlinkNoticeClose: CLOSE_LABEL,
      assignmentConflict: 'Reopen the report.'
    }
  };
  const root = {dataset: {settings: JSON.stringify(settings)}};
  const starters = new Map();
  const actions = new Map();
  const win = {
    opener: null,
    URL,
    URLSearchParams,
    FormData: class {},
    File: class {},
    Blob: class {},
    Element: class {},
    performance: {getEntriesByType: () => []},
    CarlosCsrf: {token: async () => 'synthetic token'},
    sessionStorage: {
      getItem(key) {
        if (storage === 'unavailable') throw new Error('synthetic storage failure');
        return store.has(key) ? store.get(key) : null;
      },
      setItem(key, value) {
        if (storage !== 'working') throw new Error('synthetic storage failure');
        store.set(key, value);
      },
      removeItem(key) {
        if (storage === 'unavailable') throw new Error('synthetic storage failure');
        store.delete(key);
      }
    },
    location: {origin: 'https://example.test', reload() { reloads++; }},
    setTimeout(handler, delay) { const id = nextTimer++; timers.set(id, {handler, delay}); return id; },
    clearTimeout(id) { timers.delete(id); },
    addEventListener(type, handler) { windowListeners[type].push(handler); },
    removeEventListener(type, handler) { windowListeners[type] = windowListeners[type].filter(h => h !== handler); },
    document: {
      readyState: 'loading',
      body,
      addEventListener() {},
      querySelectorAll: () => [],
      createElement: element,
      hasFocus: () => focused,
      getElementById: id => id === 'lab-display-root' ? root : reports.get(id)
    },
    prompt(_msg, initial) { prompts.push(initial); return promptAnswer; },
    alert(message) { alerts.push(message); },
    console: {error() {}},
    fetch(url) {
      return Promise.resolve({
        ok: true, status: 200, redirected: false, url: `https://example.test${url}`,
        json: async () => answer
      });
    }
  };
  win.parent = win;
  win.window = win;
  if (bootstrap) {
    win.bootstrap = {Alert: {getOrCreateInstance(box) {
      return {close() { closedByBootstrap.push(box); box.remove(); }};
    }}};
  }
  vm.createContext(win);
  vm.runInContext(carlosPageJs, win);
  const realCarlosPage = win.carlosPage;
  win.carlosPage = {
    ...realCarlosPage,
    start(name, fn) { starters.set(name, fn); },
    on(type, handlers) {
      for (const [name, fn] of Object.entries(handlers)) actions.set(`${type}:${name}`, fn);
    }
  };
  vm.runInContext(labDisplayJs, win);
  const showUnlinkNotice = () => starters.get('lab.display')();
  return {
    store, timers, reports, alerts, prompts, closedByBootstrap, windowListeners, showUnlinkNotice,
    reloads() { return reloads; },
    notices() { return [...reports.values()].flatMap(report => report.children)
      .filter(child => 'data-carlos-lab-unlink-notice' in child.attributes); },
    async unlink(labNo, nextAnswer = 'synthetic reason') {
      promptAnswer = nextAnswer;
      actions.get('click:lab.unlink')({dataset: {labNo: String(labNo), assignmentRevision: `revision-${labNo}`}});
      for (let i = 0; i < 6; i++) await new Promise(setImmediate);
    },
    fire(type) { windowListeners[type].slice().forEach(handler => handler()); },
    runTimers() { const due = [...timers.values()]; timers.clear(); due.forEach(timer => timer.handler()); }
  };
}

test('a confirmed unlink that archived readings keeps their count for the reloaded page', async () => {
  const f = fixture({answer: {success: true, archivedMeasurementCount: 3}});
  await f.unlink(17);
  const kept = JSON.parse(f.store.get(KEY));
  assert.equal(kept.labNo, '17');
  assert.equal(kept.archived, 3);
  assert.ok(Math.abs(Date.now() - kept.at) < 60000);
  assert.equal(f.reloads(), 1);
  assert.deepEqual(f.alerts, []);
});

test('an unlink that archived nothing leaves no notice', async () => {
  for (const answer of [{success: true, archivedMeasurementCount: 0}, {success: true}]) {
    const f = fixture({answer});
    await f.unlink(17);
    assert.equal(f.store.has(KEY), false);
    assert.equal(f.reloads(), 1);
  }
});

test('storage that refuses the notice does not undo a confirmed unlink', async () => {
  const f = fixture({storage: 'full', answer: {success: true, archivedMeasurementCount: 3}});
  await f.unlink(17);
  assert.equal(f.reloads(), 1);
  assert.deepEqual(f.alerts, []);
  await f.unlink(17, null);
  assert.equal(f.prompts.at(-1), 'Incorrect demographic');
});

test('the reloaded report shows the notice once as a Bootstrap status alert', () => {
  const f = fixture({kept: {labNo: '17', archived: 3, at: Date.now()}});
  f.showUnlinkNotice();
  const notices = f.notices();
  assert.equal(notices.length, 1);
  const box = notices[0];
  for (const name of ['alert', 'alert-info', 'alert-dismissible', 'fade', 'show', 'DoNotPrint']) {
    assert.ok(box.className.split(' ').includes(name), `missing ${name}`);
  }
  assert.equal(box.attributes.role, 'status');
  assert.equal(box.attributes['aria-live'], 'polite');
  assert.equal(box.children[0].textContent, 'Synthetic unlink notice. Readings archived: 3');
  assert.equal(box.children[1].className, 'btn-close');
  assert.equal(box.children[1].type, 'button');
  assert.equal(box.children[1].attributes['aria-label'], CLOSE_LABEL);
  assert.equal(f.store.has(KEY), false);
  f.showUnlinkNotice();
  assert.equal(f.notices().length, 1);
});

test('an unlink of a secondary report in All view shows the archived count on that report', async () => {
  const f = fixture({reportNumbers: [17, 23], answer: {success: true, archivedMeasurementCount: 2}});
  await f.unlink(23);
  f.showUnlinkNotice();
  assert.equal(f.reports.get('lab_17').children.length, 0);
  const [notice] = f.notices();
  assert.equal(notice?.parent, f.reports.get('lab_23'));
  assert.equal(notice.children[0].textContent, 'Synthetic unlink notice. Readings archived: 2');
  assert.equal(notice.scrolledIntoView, true);
  assert.equal(f.store.has(KEY), false);
});

test('the notice closes itself once the focused window has shown it long enough', () => {
  for (const bootstrap of [false, true]) {
    const f = fixture({kept: {labNo: '17', archived: 2, at: Date.now()}, bootstrap});
    f.showUnlinkNotice();
    assert.deepEqual([...f.timers.values()].map(timer => timer.delay), [10000]);
    f.runTimers();
    assert.equal(f.notices().length, 0);
    assert.equal(f.closedByBootstrap.length, bootstrap ? 1 : 0);
    assert.equal(f.windowListeners.focus.length + f.windowListeners.blur.length, 0);
  }
});

test('the notice waits while another window has the focus', () => {
  const f = fixture({kept: {labNo: '17', archived: 2, at: Date.now()}, focused: false});
  f.showUnlinkNotice();
  assert.equal(f.timers.size, 0);
  f.fire('focus');
  assert.equal(f.timers.size, 1);
  f.fire('blur');
  assert.equal(f.timers.size, 0);
  assert.equal(f.notices().length, 1);
  f.fire('focus');
  f.runTimers();
  assert.equal(f.notices().length, 0);
});

test('the close button dismisses the notice once and stops its timer', () => {
  const f = fixture({kept: {labNo: '17', archived: 2, at: Date.now()}, bootstrap: true});
  f.showUnlinkNotice();
  const box = f.notices()[0];
  box.children[1].click();
  box.children[1].click();
  assert.equal(f.notices().length, 0);
  assert.equal(f.closedByBootstrap.length, 1);
  assert.equal(f.timers.size, 0);
  f.fire('focus');
  assert.equal(f.timers.size, 0);
});

test('a notice for another report, an old notice or a malformed one is dropped unseen', () => {
  const kept = [
    {labNo: '23', archived: 2, at: Date.now()},
    {labNo: '17', archived: 2, at: Date.now() - 10 * 60 * 1000},
    {labNo: '17', archived: 2, at: Date.now() + 10 * 60 * 1000},
    {labNo: '17', archived: 0, at: Date.now()},
    {labNo: '17', archived: 2.5, at: Date.now()},
    {labNo: '17', archived: '2', at: Date.now()},
    {labNo: '17', archived: 2},
    'not json',
    'null'
  ];
  for (const value of kept) {
    const f = fixture({kept: value});
    f.showUnlinkNotice();
    assert.equal(f.notices().length, 0, JSON.stringify(value));
    assert.equal(f.store.has(KEY), false, JSON.stringify(value));
    assert.equal(f.timers.size, 0);
  }
});

test('unavailable storage shows nothing and raises nothing on load', () => {
  const f = fixture({storage: 'unavailable'});
  assert.doesNotThrow(() => f.showUnlinkNotice());
  assert.equal(f.notices().length, 0);
});

test('the lab page shows a kept notice after its other load handlers', () => {
  assert.match(jsp, /data-start="lab\.display"/);
  assert.match(labDisplayJs, /carlosPage\.start\('lab\.display',[\s\S]*loadHL7hx\(\);\s*showUnlinkNotice\(\);/);
  assert.match(assemblerJava, /LocaleUtils\.getMessage\(locale, "oscarMDS\.segmentDisplay\.msgUnlinkArchived"\)/);
  assert.match(assemblerJava, /LocaleUtils\.getMessage\(locale, "global\.btnClose"\)/);
});
