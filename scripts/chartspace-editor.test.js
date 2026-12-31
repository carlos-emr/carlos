/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// The layout editor's saving (chartspace-editor.js): what an answer that arrives late may still
// change, and what is waited for before the template editor is left.
const assert = require('node:assert/strict');
const path = require('node:path');
const test = require('node:test');

const { FakeDocument, byClass, byTag, make } = require('./chartspace-fake-dom.js');

const JS_DIR = path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'chartspace');
const EDITOR_PATH = path.join(JS_DIR, 'chartspace-editor.js');
const edit = require(path.join(JS_DIR, 'chartspace-edit.js'));
const layoutApi = require(path.join(JS_DIR, 'chartspace-layout.js'));
const header = require(path.join(JS_DIR, 'chartspace-header.js'));

const START = { version: 2, right: ['allergies'], sizes: { topRows: 10 } };
const OK = (layout) => ({
  ok: true,
  headers: { get: () => 'application/json' },
  json: () => Promise.resolve({ layout, source: 'PROVIDER', customised: true })
});
const REFUSED = { ok: false, headers: { get: () => 'text/html' } };
const SAVED_AS = (layout, version) => ({
  ok: true,
  status: 200,
  headers: { get: () => 'application/json' },
  json: () => Promise.resolve({ layout, source: 'PROVIDER', customised: true, version, clinicVersion: 'c1' })
});
// Another window saved first: 409 with the layout now stored and its version.
const CONFLICT = (layout, version) => ({
  ok: false,
  status: 409,
  headers: { get: () => 'application/json' },
  json: () => Promise.resolve({ layout, source: 'PROVIDER', customised: true, version, clinicVersion: 'c1', conflict: true })
});

/** Any answer: a layout, whose it is, the stored versions, and 200 or 409. */
const ANSWER = ({ layout, version, clinicVersion, source = 'PROVIDER', customised = true, status = 200 }) => ({
  ok: status === 200,
  status,
  headers: { get: () => 'application/json' },
  json: () => Promise.resolve({ layout, source, customised, version, clinicVersion, conflict: status === 409 })
});

/** What each address does, and to whose layout. */
const OPERATIONS = {
  layoutSave: { does: 'save', whose: 'provider' },
  layoutReset: { does: 'reset', whose: 'provider' },
  layoutPreset: { does: 'preset', whose: 'provider' },
  layoutCheck: { does: 'check', whose: 'provider' },
  layoutClinicSave: { does: 'save', whose: 'clinic' },
  layoutClinicReset: { does: 'reset', whose: 'clinic' }
};

const settle = async () => {
  for (let i = 0; i < 6; i++) {
    await new Promise((resolve) => setImmediate(resolve));
  }
};

/**
 * Attaches the editor to a minimal page on the fake DOM. Requests wait in a queue the test answers;
 * the save timer runs only when the test says so.
 */
function attach({ template, buttons = [], opener, extra, versions, storage } = {}) {
  const doc = new FakeDocument();
  // The add dialogs: a <dialog> opens and closes (firing close), and a form finds its inputs.
  const create = doc.createElement.bind(doc);
  doc.createElement = (tag) => {
    const node = create(tag);
    Object.defineProperty(node, 'id', {
      get: () => node.getAttribute('id') || '',
      set: (value) => node.setAttribute('id', value)
    });
    node.querySelectorAll = (selector) => (selector === 'input' ? byTag(node, 'input') : []);
    if (tag === 'dialog') {
      node.open = false;
      node.showModal = () => { node.open = true; };
      node.close = () => {
        node.open = false;
        node.dispatch('close');
      };
    }
    return node;
  };
  doc.body.classList = { toggle() {}, contains: () => false, add() {}, remove() {} };
  const token = make(doc, doc.body, 'input', { name: 'CSRF-TOKEN' });
  token.value = 'FAKE-TOKEN';
  doc.querySelector = (selector) => (selector === 'input[name="CSRF-TOKEN"]' ? token : null);
  doc.querySelectorAll = () => [];
  make(doc, doc.body, 'span', { id: 'cs-layout-status' });
  buttons.forEach((id) => make(doc, doc.body, 'button', { id }));
  if (extra) {
    extra(doc);
  }
  const main = make(doc, doc.body, 'main', {});
  const top = make(doc, main, 'section', { id: 'cs-top' });
  const requests = [];
  const timers = [];
  const told = [];
  const clinicTold = [];
  const closed = [];
  const reloaded = [];
  const win = {
    document: doc,
    URLSearchParams,
    sessionStorage: storage || { getItem: () => null, setItem() {}, removeItem() {} },
    location: { reload() { reloaded.push(true); } },
    confirm: () => true,
    close: () => closed.push(true),
    opener: opener === undefined ? null : opener,
    setTimeout: (fn) => timers.push(fn),
    clearTimeout: (id) => { if (id) { timers[id - 1] = null; } },
    fetch: (url, init) => new Promise((resolve) => requests.push({ url, init, resolve })),
    ChartSpace: { edit, layout: layoutApi, header, widgets: require(path.join(JS_DIR, 'chartspace-widgets.js')) }
  };
  if (win.opener && win.opener.ChartSpace) {
    // As on a chart (chartspace.js): what it was last told decides whether it shows the saved layout.
    const chart = win.opener.ChartSpace;
    let temporary = chart.temporary === true;
    chart.chartShowsSaved = () => !temporary;
    chart.applyLayout = (json, saved, keys, versionsJson) => {
      temporary = !saved;
      const message = { layout: JSON.parse(json), saved };
      if (keys !== undefined) {
        message.widgetKeys = JSON.parse(keys);
      }
      if (win.opener.recordVersions) {
        message.versions = JSON.parse(versionsJson);
      }
      told.push(message);
    };
    // As on a chart: the clinic version its next editor is based on, after this one's clinic write.
    chart.adoptClinicVersion = (version) => clinicTold.push(version);
  }
  global.window = win;
  delete require.cache[require.resolve(EDITOR_PATH)];
  try {
    require(EDITOR_PATH);
  } finally {
    delete global.window;
    delete require.cache[require.resolve(EDITOR_PATH)];
  }
  let current = START;
  const shown = [];
  win.ChartSpace.editor.attach({
    doc,
    options: { widgetCatalogue: { latestResult: { label: 'Latest result', single: false }, photos: { label: 'Photo', single: true } },
      canSaveClinic: true, contextPath: '/carlos', layoutVersions: versions,
      i18n: { edit: { saving: 'Saving', saved: 'Saved', saveFailed: 'Not saved', changedElsewhere: 'Changed elsewhere',
        clinicChangedElsewhere: 'Clinic changed elsewhere', changedElsewhereDraft: 'Draft not saved',
        clinicResetChangedElsewhere: 'Clinic reset refused', discarded: 'Discarded', clinicSaved: 'Clinic saved',
        clinicResetDone: 'Clinic reset', editingOn: 'Editing' } }, layout: START, template },
    cards: {},
    regions: { top },
    drawer: null,
    layout: () => current,
    relayout: (next) => { current = next; shown.push(next); },
    layoutEl: null,
    topRoom: () => Infinity,
    onFit() {},
    hasData: () => false
  });
  const grow = byClass(main, 'cs-size-top')[0];
  return {
    doc,
    requests,
    told,
    clinicTold,
    closed,
    reloaded,
    shown,
    layout: () => current,
    /** One more row above the notes, as the arrow key on its handle does. */
    change: () => grow.dispatch('keydown', { key: 'ArrowDown', shiftKey: false }),
    /** Runs the save timer, as SAVE_DELAY_MS passing would, and lets its request go out. */
    tick: async () => {
      const due = timers.splice(0).filter(Boolean);
      due.forEach((fn) => fn());
      await settle();
    },
    /** The fields of a request, with what its address stands for. */
    sent: (i) => {
      const fields = Object.fromEntries(requests[i].init.body);
      const [, operation] = /^\/carlos\/encounter\/chartspace\/(\w+)$/.exec(requests[i].url);
      assert.ok(operation in OPERATIONS, operation);
      assert.ok(!('method' in fields) && !('scope' in fields), 'the address says it');
      return { ...fields, ...OPERATIONS[operation] };
    },
    $: (id) => doc.getElementById(id)
  };
}

test('an edit made while the save before it is on its way is neither undone by its answer nor lost', async () => {
  const page = attach();
  page.change();
  await page.tick();
  assert.equal(page.requests.length, 1);
  assert.equal(JSON.parse(page.sent(0).layout).sizes.topRows, 11);
  page.change();
  page.requests[0].resolve(OK(JSON.parse(page.sent(0).layout)));
  await settle();
  assert.equal(page.layout().sizes.topRows, 12, 'the older answer leaves the newer edit on the page');
  await page.tick();
  assert.equal(page.requests.length, 2);
  assert.equal(JSON.parse(page.sent(1).layout).sizes.topRows, 12, 'and the newer edit is what is saved next');
});

test('Reset waits for the save on its way and is not undone by its answer', async () => {
  const page = attach({ buttons: ['cs-layout-reset'] });
  page.change();
  await page.tick();
  page.$('cs-layout-reset').dispatch('click');
  await settle();
  assert.equal(page.requests.length, 1, 'sent after the save, so the server applies them in order');
  page.requests[0].resolve(OK(JSON.parse(page.sent(0).layout)));
  await settle();
  assert.equal(page.requests.length, 2);
  assert.equal(page.sent(1).does, 'reset');
  assert.equal(page.layout().sizes.topRows, 11, 'the save\'s answer is not drawn over the reset');
  const reset = { version: 2, left: ['allergies'] };
  page.requests[1].resolve(OK(reset));
  await settle();
  assert.deepEqual(page.layout(), reset);
});

test('from a chart, a check answered after Discard does not bring the discarded layout back', async () => {
  const opener = { closed: false, ChartSpace: {} };
  const page = attach({ template: { sample: 'some', from: 'echart' }, buttons: ['cs-layout-discard'], opener });
  page.change();
  await page.tick();
  assert.equal(page.sent(0).does, 'check');
  page.$('cs-layout-discard').dispatch('click');
  assert.deepEqual(page.told, [{ layout: START, saved: true }]);
  page.requests[0].resolve(OK(JSON.parse(page.sent(0).layout)));
  await settle();
  assert.deepEqual(page.told, [{ layout: START, saved: true }], 'the chart keeps the saved layout');
  assert.deepEqual(page.layout(), START);
});

test('a late preview cannot change a replacement chart in the same opener', async () => {
  const opener = { closed: false, ChartSpace: {} };
  const page = attach({ template: { sample: 'some', from: 'echart' }, opener });
  page.change();
  await page.tick();
  const applied = [];
  opener.ChartSpace = { applyLayout: layout => applied.push(layout) };
  page.requests[0].resolve(OK(JSON.parse(page.sent(0).layout)));
  await settle();
  assert.deepEqual(applied, []);
  assert.deepEqual(page.told, []);
});

test('from a chart, a checked change goes to that chart with the keys the server issued for its widgets', async () => {
  const opener = { closed: false, ChartSpace: {} };
  const page = attach({ template: { sample: 'some', from: 'echart' }, opener });
  page.change();
  await page.tick();
  assert.equal(page.sent(0).does, 'check');
  const checked = JSON.parse(page.sent(0).layout);
  checked.widgets = { w1: { type: 'latestResult', title: 'Weight', settings: { types: ['WT'] } } };
  const widgetKeys = { w1: 'a'.repeat(64) };
  page.requests[0].resolve({ ok: true, headers: { get: () => 'application/json' },
    json: () => Promise.resolve({ layout: checked, checked: true, widgetKeys }) });
  await settle();
  // The chart's widget boxes read by these keys after its reload (ChartSpaceIssuedWidgets), so a
  // widget id reused for another widget is read as the widget this chart shows.
  assert.deepEqual(page.told, [{ layout: checked, saved: false, widgetKeys }]);
});

test('Done sends the change still waiting and leaves once it is saved; a failed save keeps the editor open', async () => {
  const opener = { closed: false };
  const page = attach({ template: { sample: 'some', from: '' }, buttons: ['cs-layout-done'], opener });
  page.change();
  page.$('cs-layout-done').dispatch('click');
  await settle();
  assert.equal(page.requests.length, 1, 'sent at once, not left to its timer');
  assert.equal(page.$('cs-layout-done').disabled, true);
  page.requests[0].resolve(REFUSED);
  await settle();
  assert.deepEqual(page.closed, [], 'not saved: the editor stays');
  assert.equal(page.$('cs-layout-done').disabled, false);
  assert.equal(page.$('cs-layout-status').textContent, 'Not saved');
  page.$('cs-layout-done').dispatch('click');
  await settle();
  assert.equal(page.requests.length, 2, 'Done tries the save again');
  page.requests[1].resolve(OK(JSON.parse(page.sent(1).layout)));
  await settle();
  assert.deepEqual(page.closed, [true]);
});

test('a change made while Reset is on its way is sent only once Reset is answered', async () => {
  const page = attach({ buttons: ['cs-layout-reset'] });
  page.$('cs-layout-reset').dispatch('click');
  await settle();
  assert.equal(page.requests.length, 1);
  assert.equal(page.sent(0).does, 'reset');
  page.change();
  await page.tick();
  assert.equal(page.requests.length, 1, 'the save waits for Reset, so it cannot be overwritten by it');
  page.requests[0].resolve(OK({ version: 2, left: ['allergies'] }));
  await settle();
  assert.equal(page.requests.length, 2);
  assert.equal(page.sent(1).does, 'save');
  assert.equal(JSON.parse(page.sent(1).layout).sizes.topRows, 11, 'the newer edit is what the server keeps');
  assert.deepEqual(page.reloaded, [], 'Reset\'s late answer neither redraws nor reloads the page');
  assert.equal(page.layout().sizes.topRows, 11);
});

test('from a chart, a preset checked after Discard neither reaches the chart nor reloads the page', async () => {
  const opener = { closed: false, ChartSpace: {} };
  let select = null;
  const page = attach({
    template: { sample: 'some', from: 'echart' },
    buttons: ['cs-layout-discard'],
    opener,
    extra: (doc) => {
      select = make(doc, doc.body, 'select', { id: 'cs-layout-preset' });
      select.value = 'classic';
      select.options = [{ textContent: 'FAKE wide' }];
      select.selectedIndex = 0;
    }
  });
  select.value = 'wide';
  select.dispatch('change');
  await settle();
  assert.equal(page.sent(0).does, 'check');
  assert.equal(page.sent(0).preset, 'wide');
  page.$('cs-layout-discard').dispatch('click');
  page.requests[0].resolve(OK({ version: 2, preset: 'wide', left: ['allergies'] }));
  await settle();
  assert.deepEqual(page.told, [{ layout: START, saved: true }], 'the chart keeps the saved layout');
  assert.deepEqual(page.reloaded, [], 'the page stays on the discarded-to layout');
  assert.equal(select.value, 'classic', 'the list shows the preset still in use');
  assert.equal(select.disabled, false);
});

test('from a chart, Save pressed while a preset is being checked is sent after it, and the preset gives way', async () => {
  const opener = { closed: false, ChartSpace: {} };
  let select = null;
  const page = attach({
    template: { sample: 'some', from: 'echart' },
    buttons: ['cs-layout-keep'],
    opener,
    extra: (doc) => {
      select = make(doc, doc.body, 'select', { id: 'cs-layout-preset' });
      select.value = 'classic';
      select.options = [{ textContent: 'FAKE wide' }];
      select.selectedIndex = 0;
    }
  });
  select.value = 'wide';
  select.dispatch('change');
  await settle();
  page.$('cs-layout-keep').dispatch('click');
  await settle();
  assert.equal(page.requests.length, 1, 'Save waits for the preset check, so the server applies them in order');
  page.requests[0].resolve(OK({ version: 2, preset: 'wide', left: ['allergies'] }));
  await settle();
  assert.deepEqual(page.told, [], 'the checked preset is not passed to the chart');
  assert.deepEqual(page.reloaded, []);
  assert.equal(select.value, 'classic');
  assert.equal(page.requests.length, 2);
  assert.equal(page.sent(1).does, 'save');
  assert.deepEqual(JSON.parse(page.sent(1).layout), START, 'what the page showed when Save was pressed');
  page.requests[1].resolve(OK(START));
  await settle();
  assert.deepEqual(page.told, [{ layout: START, saved: true }]);
});

test('a failed save that Reset replaced is not sent again when the template editor is left', async () => {
  const opener = { closed: false };
  const page = attach({ template: { sample: 'some', from: '' }, buttons: ['cs-layout-reset', 'cs-layout-done'], opener });
  page.change();
  await page.tick();
  page.$('cs-layout-reset').dispatch('click');
  await settle();
  page.requests[0].resolve(REFUSED);
  await settle();
  assert.equal(page.requests.length, 2);
  assert.equal(page.sent(1).does, 'reset');
  page.requests[1].resolve(OK({ version: 2, left: ['allergies'] }));
  await settle();
  page.$('cs-layout-done').dispatch('click');
  await settle();
  assert.equal(page.requests.length, 2, 'Done does not save the replaced layout over the reset');
  assert.deepEqual(page.closed, [true]);
});

test('from a chart, a new box checked after the dialog is closed and Discard pressed does not reload the page', async () => {
  const opener = { closed: false, ChartSpace: {} };
  const page = attach({ template: { sample: 'some', from: 'echart' }, buttons: ['cs-layout-add-widget', 'cs-layout-discard'], opener });
  page.$('cs-layout-add-widget').dispatch('click');
  const adder = byClass(page.doc.body, 'cs-adder')[0];
  assert.equal(adder.open, true);
  const type = page.$('cs-w-type');
  type.value = 'photos';
  type.dispatch('change');
  byClass(adder, 'cs-adder-form')[0].dispatch('submit');
  await settle();
  // The first request is the list the dialog opened on (Latest result's measurements).
  assert.match(page.requests[0].url, /\/encounter\/chartspace\/widgetOptionsMeasurements$/);
  assert.equal(page.sent(1).does, 'check');
  assert.ok(JSON.stringify(JSON.parse(page.sent(1).layout).widgets).includes('photos'));
  adder.close();
  page.$('cs-layout-discard').dispatch('click');
  page.requests[1].resolve(OK(JSON.parse(page.sent(1).layout)));
  await settle();
  assert.deepEqual(page.reloaded, [], 'the page stays on the discarded-to layout');
  assert.deepEqual(page.told, [{ layout: START, saved: true }], 'the chart is not given the checked box');
  assert.deepEqual(page.layout(), START);
});

test('a header item saved after the dialog is closed and the layout changed does not reload the page over that change', async () => {
  const page = attach({ buttons: ['cs-layout-add-header'] });
  page.$('cs-layout-add-header').dispatch('click');
  const adder = byClass(page.doc.body, 'cs-header-adder')[0];
  assert.equal(adder.open, true);
  const patient = byClass(adder, 'cs-header-choices')[0].children[0];
  patient.dispatch('click');
  byClass(adder, 'btn-primary')[0].dispatch('click');
  await settle();
  assert.equal(page.requests.length, 1);
  assert.equal(page.sent(0).does, 'save');
  adder.close();
  page.change();
  page.requests[0].resolve(OK(JSON.parse(page.sent(0).layout)));
  await settle();
  assert.deepEqual(page.reloaded, [], 'the later change is not cut off by a reload');
  await page.tick();
  assert.equal(page.requests.length, 2, 'and is saved');
  assert.equal(JSON.parse(page.sent(1).layout).sizes.topRows, 11);
});

function chartEditor({ temporary = false, versions, recordVersions = false } = {}) {
  return attach({ template: { sample: 'some', from: 'echart' }, opener: { closed: false, recordVersions, ChartSpace: { temporary } },
    versions, buttons: ['cs-layout-keep', 'cs-layout-done', 'cs-layout-discard', 'cs-layout-save-clinic', 'cs-layout-reset-clinic'] });
}

test('a refused provider save blocks Done until Discard or a successful explicit retry', async () => {
  const page = chartEditor();
  page.change();
  page.$('cs-layout-keep').dispatch('click');
  page.$('cs-layout-done').dispatch('click');
  await settle();
  page.requests[0].resolve(REFUSED);
  await settle();
  assert.deepEqual(page.closed, []);
  assert.equal(page.requests.length, 1);
  page.$('cs-layout-discard').dispatch('click');
  page.$('cs-layout-done').dispatch('click');
  await settle();
  assert.equal(page.closed.length, 1);
});

test('Discard waits for a pending provider save and restores the committed snapshot', async () => {
  const page = chartEditor();
  page.change();
  page.$('cs-layout-keep').dispatch('click');
  await settle();
  const saved = JSON.parse(page.sent(0).layout);
  page.$('cs-layout-discard').dispatch('click');
  assert.deepEqual(page.told, []);
  page.requests[0].resolve(OK(saved));
  await settle();
  assert.deepEqual(page.told, [{ layout: saved, saved: true }]);
});

test('clinic save precedes reset and Done waits for both outcomes', async () => {
  const page = chartEditor();
  page.$('cs-layout-save-clinic').dispatch('click');
  page.$('cs-layout-reset-clinic').dispatch('click');
  page.$('cs-layout-done').dispatch('click');
  await settle();
  assert.equal(page.requests.length, 1);
  assert.equal(page.sent(0).does, 'save');
  assert.deepEqual(page.closed, []);
  page.requests[0].resolve(OK(START));
  await settle();
  assert.equal(page.sent(1).does, 'reset');
  assert.deepEqual(page.closed, []);
  page.requests[1].resolve(OK(START));
  await settle();
  assert.equal(page.closed.length, 1);
});

test('a provider change waiting for its timer is saved, not dropped, when the clinic default is reset', async () => {
  // Reset of the clinic default replaces only the clinic's layout. The provider's change still
  // waiting to be saved goes first, so the reset's answer (their effective layout) already holds it.
  const page = attach({ buttons: ['cs-layout-reset-clinic'] });
  page.change();
  page.$('cs-layout-reset-clinic').dispatch('click');
  await settle();
  assert.equal(page.requests.length, 1, 'one write at a time');
  assert.equal(page.sent(0).does, 'save');
  assert.equal(page.sent(0).whose, 'provider');
  const saved = JSON.parse(page.sent(0).layout);
  assert.equal(saved.sizes.topRows, 11);
  page.requests[0].resolve(OK(saved));
  await settle();
  assert.equal(page.requests.length, 2);
  assert.equal(page.sent(1).does, 'reset');
  assert.equal(page.sent(1).whose, 'clinic');
  page.requests[1].resolve(OK(saved));
  await settle();
  assert.equal(page.layout().sizes.topRows, 11);
  await page.tick();
  assert.equal(page.requests.length, 2, 'nothing is left to send');
});

test('a change made while a save is on its way is still saved, and not redrawn over, when the clinic default is reset', async () => {
  const page = attach({ buttons: ['cs-layout-reset-clinic'] });
  page.change();
  await page.tick();
  const first = JSON.parse(page.sent(0).layout);
  page.change();
  page.$('cs-layout-reset-clinic').dispatch('click');
  await settle();
  page.requests[0].resolve(OK(first));
  await settle();
  assert.equal(page.sent(1).does, 'reset');
  // The server answers with what it holds: the first save, not the change still to be sent.
  page.requests[1].resolve(OK(first));
  await settle();
  assert.equal(page.layout().sizes.topRows, 12, 'the reset\'s answer is not drawn over the newer change');
  assert.equal(page.requests.length, 3);
  assert.equal(page.sent(2).does, 'save');
  assert.equal(JSON.parse(page.sent(2).layout).sizes.topRows, 12);
});

test('a failed provider save is still sent again by Done after the clinic default is reset', async () => {
  const page = attach({ template: { sample: 'some', from: 'preferences' },
    buttons: ['cs-layout-reset-clinic', 'cs-layout-done'] });
  page.change();
  await page.tick();
  page.requests[0].resolve(REFUSED);
  await settle();
  page.$('cs-layout-reset-clinic').dispatch('click');
  await settle();
  assert.equal(page.sent(1).does, 'reset');
  page.requests[1].resolve(OK(START));
  await settle();
  assert.equal(page.layout().sizes.topRows, 11, 'the unsaved change stays on the page');
  page.$('cs-layout-done').dispatch('click');
  await settle();
  assert.equal(page.requests.length, 3, 'Done sends the change that failed');
  assert.equal(page.sent(2).does, 'save');
  assert.equal(page.sent(2).whose, 'provider');
  assert.equal(JSON.parse(page.sent(2).layout).sizes.topRows, 11);
});

test('from a chart, resetting the clinic default keeps the chart\'s unsaved preview, and Save stores it', async () => {
  const page = chartEditor();
  page.change();
  page.$('cs-layout-reset-clinic').dispatch('click');
  await settle();
  assert.equal(page.sent(0).does, 'check', 'the change waiting for its timer is shown on the chart first');
  const preview = JSON.parse(page.sent(0).layout);
  assert.equal(preview.sizes.topRows, 11);
  page.requests[0].resolve(OK(preview));
  await settle();
  assert.deepEqual(page.told, [{ layout: preview, saved: false }]);
  assert.equal(page.sent(1).does, 'reset');
  assert.equal(page.sent(1).whose, 'clinic');
  // The provider's saved layout, which is not what the chart shows.
  page.requests[1].resolve(OK(START));
  await settle();
  assert.equal(page.layout().sizes.topRows, 11, 'the editor still shows what the chart shows');
  assert.equal(page.told.length, 1, 'and the chart is not told anything else');
  page.$('cs-layout-keep').dispatch('click');
  await settle();
  assert.equal(page.sent(2).does, 'save');
  assert.equal(page.sent(2).whose, 'provider');
  assert.equal(JSON.parse(page.sent(2).layout).sizes.topRows, 11);
});

test('Discard waits for the clinic save and restores its effective layout', async () => {
  const page = chartEditor();
  page.$('cs-layout-save-clinic').dispatch('click');
  await settle();
  page.$('cs-layout-discard').dispatch('click');
  assert.deepEqual(page.told, []);
  const effective = { version: 2, right: ['allergies'], sizes: { topRows: 8 } };
  page.requests[0].resolve(OK(effective));
  await settle();
  assert.deepEqual(page.told, [{layout: effective, saved: true}]);
  assert.deepEqual(page.layout(), effective);
});

test('from a chart, Discard after a clinic reset goes back to the saved layout the reset answered with', async () => {
  const page = chartEditor();
  page.change();
  await page.tick();
  page.requests[0].resolve(OK(JSON.parse(page.sent(0).layout)));
  await settle();
  page.$('cs-layout-reset-clinic').dispatch('click');
  await settle();
  // A provider who follows the clinic default now has the reset clinic layout as their saved one.
  const clinic = { version: 2, right: ['allergies'], sizes: { topRows: 8 } };
  page.requests[1].resolve(OK(clinic));
  await settle();
  assert.equal(page.layout().sizes.topRows, 11);
  page.$('cs-layout-discard').dispatch('click');
  await settle();
  assert.deepEqual(page.told[page.told.length - 1], { layout: clinic, saved: true });
  assert.deepEqual(page.layout(), clinic);
});

test('from a chart that shows the saved layout, a clinic reset is shown on the chart and here', async () => {
  const page = chartEditor();
  page.$('cs-layout-reset-clinic').dispatch('click');
  await settle();
  assert.equal(page.sent(0).does, 'reset');
  const clinic = { version: 2, right: ['allergies'], sizes: { topRows: 8 } };
  page.requests[0].resolve(OK(clinic));
  await settle();
  assert.deepEqual(page.told, [{ layout: clinic, saved: true }]);
  assert.deepEqual(page.layout(), clinic);
});

test('an editor reopened over a chart that shows a layout for it alone keeps that layout through a clinic reset', async () => {
  const page = chartEditor({ temporary: true });
  page.$('cs-layout-reset-clinic').dispatch('click');
  await settle();
  page.requests[0].resolve(OK({ version: 2, right: ['allergies'], sizes: { topRows: 8 } }));
  await settle();
  assert.deepEqual(page.told, [], 'the chart keeps its layout');
  assert.deepEqual(page.layout(), START, 'and this page keeps showing it');
  page.$('cs-layout-keep').dispatch('click');
  await settle();
  assert.equal(page.sent(1).does, 'save');
  assert.deepEqual(JSON.parse(page.sent(1).layout), START);
});

test('a failed clinic save prevents immediate navigation', async () => {
  const page = chartEditor();
  page.$('cs-layout-save-clinic').dispatch('click');
  page.$('cs-layout-done').dispatch('click');
  await settle();
  page.requests[0].resolve(REFUSED);
  await settle();
  assert.deepEqual(page.closed, []);
});

test('a clinic save refused because another administrator saved first keeps Done from leaving once, with its own message', async () => {
  const page = chartEditor({ versions: { provider: 'v1', clinic: 'c1' } });
  page.$('cs-layout-save-clinic').dispatch('click');
  page.$('cs-layout-done').dispatch('click');
  await settle();
  page.requests[0].resolve(ANSWER({ layout: START, version: 'v1', clinicVersion: 'c9', status: 409 }));
  await settle();
  assert.deepEqual(page.closed, [], 'the administrator sees that the clinic default was not saved');
  assert.equal(page.$('cs-layout-status').textContent, 'Clinic changed elsewhere');
  page.$('cs-layout-done').dispatch('click');
  await settle();
  assert.equal(page.closed.length, 1, 'once: leaving again keeps the other administrator\'s layout');
});

test('a refused Save for every chart stays unsaved after a chart-only check succeeds, until Save is tried again', async () => {
  let sample = null;
  const page = attach({ template: { sample: 'some', from: 'echart' }, opener: { closed: false, ChartSpace: {} },
    buttons: ['cs-layout-keep', 'cs-layout-done', 'cs-layout-discard'],
    extra: (doc) => {
      sample = make(doc, doc.body, 'select', { id: 'cs-template-sample' });
      sample.value = 'some';
    } });
  page.change();
  page.$('cs-layout-keep').dispatch('click');
  await settle();
  assert.equal(page.sent(0).does, 'save');
  page.requests[0].resolve(REFUSED);
  await settle();
  assert.equal(page.$('cs-layout-status').textContent, 'Not saved');
  // A later change is checked for the chart alone: that it was checked saves nothing.
  page.change();
  await page.tick();
  assert.equal(page.sent(1).does, 'check');
  page.requests[1].resolve(OK(JSON.parse(page.sent(1).layout)));
  await settle();
  page.$('cs-layout-done').dispatch('click');
  await settle();
  assert.deepEqual(page.closed, [], 'Done keeps the editor open: the change is still not saved for every chart');
  assert.equal(page.$('cs-layout-status').textContent, 'Not saved');
  sample.value = 'lots';
  sample.dispatch('change');
  await settle();
  assert.equal(sample.value, 'some', 'nor is another sample patient opened over it');
  assert.equal(sample.disabled, false);
  assert.equal(page.requests.length, 2, 'neither sends anything: only Save stores it');
  page.$('cs-layout-keep').dispatch('click');
  await settle();
  assert.equal(page.sent(2).does, 'save');
  page.requests[2].resolve(OK(JSON.parse(page.sent(2).layout)));
  await settle();
  page.$('cs-layout-done').dispatch('click');
  await settle();
  assert.deepEqual(page.closed, [true]);
});

test('clinic reset then save: the save goes after the reset, with the layout shown when it was pressed, and Done waits for it', async () => {
  const page = chartEditor();
  page.$('cs-layout-reset-clinic').dispatch('click');
  page.$('cs-layout-save-clinic').dispatch('click');
  page.change();
  page.$('cs-layout-done').dispatch('click');
  await settle();
  assert.equal(page.requests.length, 1, 'the save waits, so a slow reset cannot land on top of it');
  assert.equal(page.sent(0).does, 'reset');
  assert.equal(page.sent(0).whose, 'clinic');
  page.requests[0].resolve(OK(START));
  await settle();
  assert.equal(page.requests.length, 2);
  assert.equal(page.sent(1).does, 'save');
  assert.equal(page.sent(1).whose, 'clinic');
  assert.deepEqual(JSON.parse(page.sent(1).layout), START, 'not the change made after it was pressed');
  assert.deepEqual(page.closed, [], 'Done waits for the clinic save');
  page.requests[1].resolve(OK(START));
  await settle();
  // Done also sent the change still waiting (checked for the chart alone), after the clinic save.
  assert.equal(page.sent(2).does, 'check');
  assert.deepEqual(page.closed, []);
  page.requests[2].resolve(OK(JSON.parse(page.sent(2).layout)));
  await settle();
  assert.deepEqual(page.closed, [true]);
});

test('a refused Reset or preset leaves the editor open when Done was pressed during the request', async () => {
  for (const operation of ['reset', 'preset']) {
    const opener = { closed: false };
    let select;
    const page = attach({
      template: { sample: 'some', from: '' }, buttons: ['cs-layout-reset', 'cs-layout-done'], opener,
      extra: doc => {
        select = make(doc, doc.body, 'select', { id: 'cs-layout-preset' });
        select.value = 'classic';
        select.options = [{ textContent: 'FAKE wide' }];
        select.selectedIndex = 0;
      }
    });
    if (operation === 'preset') {
      select.value = 'wide';
      select.dispatch('change');
    } else {
      page.$('cs-layout-reset').dispatch('click');
    }
    page.$('cs-layout-done').dispatch('click');
    await settle();
    assert.equal(page.sent(0).does, operation);
    page.requests[0].resolve(REFUSED);
    await settle();
    assert.deepEqual(page.closed, [], operation);
    assert.equal(page.$('cs-layout-status').textContent, 'Not saved');
    assert.equal(page.$('cs-layout-done').disabled, false);
    page.change();
    page.$('cs-layout-done').dispatch('click');
    await settle();
    assert.equal(page.sent(1).does, 'save');
    page.requests[1].resolve(OK(JSON.parse(page.sent(1).layout)));
    await settle();
    assert.deepEqual(page.closed, [true]);
  }
});

test('a checked layout cannot be reported as applied after the opener left the chart', async () => {
  const opener = { closed: false, ChartSpace: {} };
  const page = attach({ template: { sample: 'some', from: 'echart' }, opener,
    buttons: ['cs-layout-keep', 'cs-layout-done'] });
  page.change();
  page.$('cs-layout-done').dispatch('click');
  await settle();
  delete opener.ChartSpace;
  page.requests[0].resolve(OK(JSON.parse(page.sent(0).layout)));
  await settle();
  assert.deepEqual(page.closed, []);
  assert.deepEqual(page.told, []);
  assert.equal(page.$('cs-layout-status').textContent, 'Not saved');
  // Saving for every chart remains possible without an opener.
  page.$('cs-layout-keep').dispatch('click');
  await settle();
  page.requests[1].resolve(OK(JSON.parse(page.sent(1).layout)));
  await settle();
  page.$('cs-layout-done').dispatch('click');
  await settle();
  assert.deepEqual(page.closed, [true]);
});

test('a successful HTTP response missing the saved layout cannot close the editor', async () => {
  const page = chartEditor();
  page.change();
  page.$('cs-layout-keep').dispatch('click');
  page.$('cs-layout-done').dispatch('click');
  await settle();
  page.requests[0].resolve({ ...OK(START), json: async () => ({ status: 'ERROR' }) });
  await settle();
  assert.deepEqual(page.closed, []);
  assert.deepEqual(page.told, []);
  assert.equal(page.$('cs-layout-status').textContent, 'Not saved');
});

test('the widget catalogue combines the server limits with the configured browser factories', () => {
  const registry = require(path.join(JS_DIR, 'chartspace-widgets.js'));
  const widgetCatalogue = {
    latestResult: { label: 'Latest', single: false },
    ocean: { label: 'Ocean', single: true },
    photos: { label: 'Photo', single: true },
    future: { label: 'Future', single: false }
  };
  const options = { widgetCatalogue, ocean: { configured: true } };
  const existing = { w1: { type: 'latestResult' }, w2: { type: 'photos' } };
  assert.deepEqual(registry.choices(options, existing), [['latestResult', 'Latest'], ['ocean', 'Ocean']]);
  assert.deepEqual(registry.choices({ widgetCatalogue }, existing), [['latestResult', 'Latest']]);
  assert.deepEqual(registry.choices(options, { w1: { type: 'ocean' } }), [['latestResult', 'Latest'], ['photos', 'Photo']]);
  assert.deepEqual(registry.choices({}, {}), []);
});

test('row widget factories keep single codes, ordered measurement arrays and numeric form IDs distinct', () => {
  const registry = require(path.join(JS_DIR, 'chartspace-widgets.js'));
  const choices = [{ value: 'BP' }, { value: 'WT' }];
  assert.deepEqual(registry.get('latestResult').settings(choices), { mtype: 'BP' });
  assert.deepEqual(registry.get('findings').settings(choices), { mtypes: ['BP', 'WT'] });
  assert.deepEqual(registry.get('links').settings([{ value: '27' }, { value: '4' }]), { eforms: [27, 4] });
  assert.equal(registry.get('latestResult').many, false);
  assert.equal(registry.get('links').list, 'eforms');
  assert.equal(registry.get('findings').refreshWith, 'measurements');
});

test('photo refreshes both document views on a confirmed or ambiguous write while Ocean stays external', () => {
  const registry = require(path.join(JS_DIR, 'chartspace-widgets.js'));
  const refreshed = [];
  const cs = { photoBlock: (id, config) => config, oceanBlock: (id, shown) => shown };
  const options = { template: { sample: 'lots' }, ocean: { shown: false } };
  const photo = registry.get('photos').create(cs, 'w7', options, id => refreshed.push(id));
  assert.equal(photo.sample, true);
  assert.equal(photo.canWrite, false);
  photo.onSaved();
  photo.onUncertain();
  assert.deepEqual(refreshed, ['w7', 'documents', 'w7', 'documents']);
  assert.equal(registry.get('ocean').external, true);
  assert.equal(registry.get('ocean').create(cs, 'w9', options), false);
});

test('the editor reads the layout format the server writes', () => {
  // The editor refuses any other format (below), so a server version bump that skipped the editor
  // would make every save fail; this keeps the two in step.
  const fs = require('node:fs');
  const path = require('node:path');
  const root = path.join(__dirname, '..');
  const java = fs.readFileSync(
    path.join(root, 'src/main/java/io/github/carlos_emr/carlos/chartspace/ChartSpaceLayout.java'), 'utf8');
  const editor = fs.readFileSync(path.join(root, 'src/main/webapp/js/chartspace/chartspace-editor.js'), 'utf8');
  const server = java.match(/public static final int CURRENT_VERSION = (\d+);/);
  const client = editor.match(/var LAYOUT_VERSION = (\d+);/);
  assert.ok(server && client, 'both version declarations must still be found');
  assert.equal(client[1], server[1]);
});

test('an incompatible layout response leaves the current configuration in the editor', async () => {
  const page = attach();
  page.change();
  await page.tick();
  const current = page.layout();
  page.requests[0].resolve(OK({ version: 3, right: [] }));
  await settle();
  assert.deepEqual(page.layout(), current);
  assert.equal(page.$('cs-layout-status').textContent, 'Not saved');
});

test('a save sends the version it is based on, and the next one the version its answer gave', async () => {
  const page = attach({ versions: { provider: 'v1', clinic: 'c1' } });
  page.change();
  await page.tick();
  assert.equal(page.sent(0).basedOn, 'v1');
  page.requests[0].resolve(SAVED_AS(JSON.parse(page.sent(0).layout), 'v2'));
  await settle();
  page.change();
  await page.tick();
  assert.equal(page.sent(1).basedOn, 'v2');
});

test('a save also sends the clinic version, which counts while the layout shown is the inherited clinic one', async () => {
  const page = attach({ versions: { provider: '', clinic: 'c1' } });
  page.change();
  await page.tick();
  assert.equal(page.sent(0).basedOn, '');
  assert.equal(page.sent(0).clinicBasedOn, 'c1');
});

test('Reset sends the version it is based on, and a refusal shows the layout now stored', async () => {
  const page = attach({ buttons: ['cs-layout-reset'], versions: { provider: 'v1', clinic: 'c1' } });
  page.$('cs-layout-reset').dispatch('click');
  await settle();
  assert.equal(page.sent(0).does, 'reset');
  assert.equal(page.sent(0).basedOn, 'v1');
  const elsewhere = { version: 2, left: ['allergies'], sizes: { topRows: 4 } };
  page.requests[0].resolve(ANSWER({ layout: elsewhere, version: 'v9', clinicVersion: 'c1', status: 409 }));
  await settle();
  assert.deepEqual(page.layout(), elsewhere);
  assert.equal(page.$('cs-layout-status').textContent, 'Changed elsewhere');
});

test('a preset sends the version it is based on, and a refusal shows the layout now stored rather than reload', async () => {
  const page = attach({ versions: { provider: 'v1', clinic: 'c1' }, extra: (doc) => {
    const select = make(doc, doc.body, 'select', { id: 'cs-layout-preset' });
    select.value = 'familyPractice';
    select.options = [{ textContent: 'Cardiology' }];
    select.selectedIndex = 0;
  } });
  const select = page.$('cs-layout-preset');
  select.value = 'cardiology';
  select.dispatch('change');
  await settle();
  assert.equal(page.sent(0).does, 'preset');
  assert.equal(page.sent(0).basedOn, 'v1');
  const elsewhere = { version: 2, left: ['allergies'], sizes: { topRows: 4 } };
  page.requests[0].resolve(ANSWER({ layout: elsewhere, version: 'v9', clinicVersion: 'c1', status: 409 }));
  await settle();
  assert.deepEqual(page.reloaded, []);
  assert.deepEqual(page.layout(), elsewhere);
  assert.equal(select.value, 'familyPractice');
});

test('a provider autosave never moves the clinic\'s version on, so a clinic save is still checked against the clinic layout shown', async () => {
  const page = attach({ buttons: ['cs-layout-save-clinic'], versions: { provider: 'p1', clinic: 'c0' } });
  page.change();
  await page.tick();
  page.requests[0].resolve(ANSWER({ layout: JSON.parse(page.sent(0).layout), version: 'p2', clinicVersion: 'c1' }));
  await settle();
  page.$('cs-layout-save-clinic').dispatch('click');
  await settle();
  assert.equal(page.sent(1).whose, 'clinic');
  assert.equal(page.sent(1).basedOn, 'c0', 'another administrator\'s c1 was never shown here');
  page.change();
  await page.tick();
  page.requests[1].resolve(ANSWER({ layout: START, version: 'p7', clinicVersion: 'c2' }));
  await settle();
  assert.equal(page.sent(2).basedOn, 'p2', 'and a clinic save never moves the provider\'s on');
  page.$('cs-layout-save-clinic').dispatch('click');
  page.requests[2].resolve(ANSWER({ layout: JSON.parse(page.sent(2).layout), version: 'p3', clinicVersion: 'c2' }));
  await settle();
  assert.equal(page.sent(3).basedOn, 'c2', 'the clinic save\'s own answer is the clinic\'s basis');
});

test('a layout the page shows after a refusal brings both versions when it is the inherited clinic layout', async () => {
  const page = attach({ versions: { provider: '', clinic: 'c0' } });
  page.change();
  await page.tick();
  const clinic = { version: 2, left: ['allergies'], sizes: { topRows: 4 } };
  page.requests[0].resolve(ANSWER({ layout: clinic, version: '', clinicVersion: 'c1', source: 'CLINIC', status: 409 }));
  await settle();
  page.change();
  await page.tick();
  assert.equal(page.sent(1).basedOn, '');
  assert.equal(page.sent(1).clinicBasedOn, 'c1', 'the clinic layout now shown is the basis');
});

test('a Reset pressed while a save is on its way is not sent once that save is refused, and the refusal is shown once', async () => {
  const page = attach({ buttons: ['cs-layout-reset'], versions: { provider: 'v1', clinic: 'c1' } });
  page.change();
  await page.tick();
  page.$('cs-layout-reset').dispatch('click');
  await settle();
  const elsewhere = { version: 2, left: ['allergies'], sizes: { topRows: 4 } };
  page.requests[0].resolve(ANSWER({ layout: elsewhere, version: 'v9', clinicVersion: 'c1', status: 409 }));
  await settle();
  assert.equal(page.requests.length, 1, 'the Reset was made against the layout shown then: not sent with v9');
  assert.deepEqual(page.layout(), elsewhere);
  assert.equal(page.shown.filter((layout) => layout === elsewhere).length, 1, 'drawn once, by the Reset\'s own handler');
  assert.equal(page.$('cs-layout-status').textContent, 'Changed elsewhere');
  page.change();
  await page.tick();
  assert.equal(page.sent(1).basedOn, 'v9', 'a new change is based on the layout now shown');
});

test('queued writes still follow a save that succeeded', async () => {
  const page = attach({ buttons: ['cs-layout-reset'], versions: { provider: 'v1', clinic: 'c1' } });
  page.change();
  await page.tick();
  page.$('cs-layout-reset').dispatch('click');
  page.requests[0].resolve(ANSWER({ layout: JSON.parse(page.sent(0).layout), version: 'v2', clinicVersion: 'c1' }));
  await settle();
  assert.equal(page.sent(1).does, 'reset');
  assert.equal(page.sent(1).basedOn, 'v2');
});

test('clinic saves confirmed before a clinic refusal are not sent against the clinic version it brought', async () => {
  const page = attach({ buttons: ['cs-layout-save-clinic'], versions: { provider: 'v1', clinic: 'c1' } });
  page.$('cs-layout-save-clinic').dispatch('click');
  page.$('cs-layout-save-clinic').dispatch('click');
  await settle();
  page.requests[0].resolve(ANSWER({ layout: START, version: 'v1', clinicVersion: 'c9', status: 409 }));
  await settle();
  assert.equal(page.requests.length, 1, 'the second was confirmed for the older clinic layout');
  assert.equal(page.$('cs-layout-status').textContent, 'Clinic changed elsewhere');
  page.$('cs-layout-save-clinic').dispatch('click');
  await settle();
  assert.equal(page.sent(1).basedOn, 'c9', 'confirmed again: replaces the other administrator\'s layout knowingly');
});

test('from a chart, a second Save queued behind a refused one is not sent, and the chart gets the layout now stored', async () => {
  const page = chartEditor({ versions: { provider: 'v1', clinic: 'c1' } });
  page.$('cs-layout-keep').dispatch('click');
  await settle();
  page.change();
  page.$('cs-layout-keep').dispatch('click');
  await settle();
  const elsewhere = { version: 2, left: ['allergies'], sizes: { topRows: 4 } };
  page.requests[0].resolve(ANSWER({ layout: elsewhere, version: 'v9', clinicVersion: 'c1', status: 409 }));
  await settle();
  assert.equal(page.requests.length, 1);
  assert.deepEqual(page.layout(), elsewhere);
  assert.deepEqual(page.told.at(-1), { layout: elsewhere, saved: true });
});

test('from a chart, a Save refused while the provider went on editing warns, and the draft stays based on its version', async () => {
  const page = chartEditor({ versions: { provider: 'v1', clinic: 'c1' } });
  page.$('cs-layout-keep').dispatch('click');
  await settle();
  page.change();
  const elsewhere = { version: 2, left: ['allergies'], sizes: { topRows: 4 } };
  page.requests[0].resolve(ANSWER({ layout: elsewhere, version: 'v9', clinicVersion: 'c1', status: 409 }));
  await settle();
  assert.equal(page.$('cs-layout-status').textContent, 'Draft not saved', 'the draft shown is unsaved, not the stored layout');
  assert.equal(page.layout().sizes.topRows, 11, 'the newer draft stays on the page');
  page.$('cs-layout-keep').dispatch('click');
  await settle();
  assert.equal(page.sent(1).does, 'save');
  assert.equal(page.sent(1).basedOn, 'v1', 'still based on v1: refused again, never stored over v9 unseen');
});

test('from a chart, a draft left after a refused Save keeps Done from leaving once', async () => {
  const page = chartEditor({ versions: { provider: 'v1', clinic: 'c1' } });
  page.$('cs-layout-keep').dispatch('click');
  await settle();
  page.change();
  page.requests[0].resolve(ANSWER({ layout: START, version: 'v9', clinicVersion: 'c1', status: 409 }));
  await settle();
  await page.tick();
  page.requests.slice(1).forEach((r) => r.resolve(OK(JSON.parse(Object.fromEntries(r.init.body).layout))));
  await settle();
  page.$('cs-layout-done').dispatch('click');
  await settle();
  assert.deepEqual(page.closed, []);
  assert.equal(page.$('cs-layout-status').textContent, 'Draft not saved');
});

test('from a chart, the chart is told the versions each layout it is given stands on', async () => {
  const page = chartEditor({ versions: { provider: 'v1', clinic: 'c1' }, recordVersions: true });
  page.change();
  await page.tick();
  page.requests[0].resolve(OK(JSON.parse(page.sent(0).layout)));
  await settle();
  assert.deepEqual(page.told[0].versions, { provider: 'v1', clinic: 'c1' }, 'a change for the chart alone: what it was made from');
  page.$('cs-layout-keep').dispatch('click');
  await settle();
  page.requests[1].resolve(ANSWER({ layout: JSON.parse(page.sent(1).layout), version: 'v2', clinicVersion: 'c5' }));
  await settle();
  assert.deepEqual(page.told.at(-1).versions, { provider: 'v2', clinic: 'c1' }, 'saved: the provider\'s new version');
});

test('a widget change in another window reloads the page with the editor open and says why', async () => {
  const stored = new Map();
  const storage = { getItem: (k) => (stored.has(k) ? stored.get(k) : null), setItem: (k, v) => stored.set(k, String(v)),
    removeItem: (k) => stored.delete(k) };
  const page = attach({ versions: { provider: 'v1', clinic: 'c1' }, storage });
  page.change();
  await page.tick();
  const withWidget = { version: 2, right: ['w1'], widgets: { w1: { type: 'photos', title: 'FAKE', settings: {} } } };
  page.requests[0].resolve(ANSWER({ layout: withWidget, version: 'v9', clinicVersion: 'c1', status: 409 }));
  await settle();
  assert.equal(page.reloaded.length, 1);
  assert.equal(stored.get('chartspace.editing.notice'), 'changedElsewhere');

  const after = attach({ versions: { provider: 'v9', clinic: 'c1' }, storage });
  assert.equal(after.$('cs-layout-status').textContent, 'Changed elsewhere', 'shown once the page is back');
  assert.equal(stored.size, 0);
});

test('a save refused only because the answer to this page\'s own earlier save was lost is sent again, keeping the newer edit', async () => {
  const page = attach({ versions: { provider: 'v1', clinic: 'c1' } });
  page.change();
  await page.tick();
  const first = JSON.parse(page.sent(0).layout);
  page.requests[0].resolve(Promise.reject(new Error('connection reset')));
  await settle();
  page.change();
  await page.tick();
  assert.equal(page.sent(1).basedOn, 'v1');
  page.requests[1].resolve(ANSWER({ layout: first, version: 'v2', clinicVersion: 'c1', status: 409 }));
  await settle();
  assert.equal(page.requests.length, 3, 'sent again');
  assert.equal(page.sent(2).basedOn, 'v2', 'based on the save that was stored after all');
  assert.equal(JSON.parse(page.sent(2).layout).sizes.topRows, 12, 'with the newer edit');
  assert.equal(page.layout().sizes.topRows, 12, 'which the page still shows');
  assert.notEqual(page.$('cs-layout-status').textContent, 'Changed elsewhere');
});

test('a page given no version (an older one) saves without one', async () => {
  const page = attach();
  page.change();
  await page.tick();
  assert.equal('basedOn' in page.sent(0), false);
});

test('a save refused because another window saved first shows that layout and sends nothing over it', async () => {
  const page = attach({ versions: { provider: 'v1', clinic: 'c1' } });
  page.change();
  await page.tick();
  page.change(); // waits behind the save on its way
  const elsewhere = { version: 2, left: ['allergies'], sizes: { topRows: 4 } };
  page.requests[0].resolve(CONFLICT(elsewhere, 'v9'));
  await settle();
  await page.tick();
  assert.equal(page.requests.length, 1, 'the change waiting is not sent over the other window\'s layout');
  assert.deepEqual(page.layout(), elsewhere);
  assert.equal(page.$('cs-layout-status').textContent, 'Changed elsewhere');
  page.change();
  await page.tick();
  assert.equal(page.sent(1).basedOn, 'v9', 'a new change is based on the layout now shown');
  assert.equal(JSON.parse(page.sent(1).layout).sizes.topRows, 5);
});

test('from a chart, Discard pressed while a Save is on its way restores the layout now stored when that Save is refused', async () => {
  const page = chartEditor({ versions: { provider: 'v1', clinic: 'c1' } });
  page.change();
  page.$('cs-layout-keep').dispatch('click');
  await settle();
  page.$('cs-layout-discard').dispatch('click');
  assert.deepEqual(page.told, [], 'Discard waits for the Save on its way');
  const elsewhere = { version: 2, left: ['allergies'], sizes: { topRows: 4 } };
  page.requests[0].resolve(ANSWER({ layout: elsewhere, version: 'v9', clinicVersion: 'c1', status: 409 }));
  await settle();
  assert.deepEqual(page.told, [{ layout: elsewhere, saved: true }], 'the chart shows the other window\'s layout, not the older one');
  assert.deepEqual(page.layout(), elsewhere);
  assert.equal(page.$('cs-layout-status').textContent, 'Changed elsewhere', 'the stored layout is the one shown');
  page.$('cs-layout-keep').dispatch('click');
  await settle();
  assert.equal(page.sent(1).does, 'save');
  assert.equal(page.sent(1).basedOn, 'v9', 'a Save after Discard stands on the stored version');
});

test('from a chart, Discard after a successful Save goes back to that Save\'s layout', async () => {
  const page = chartEditor({ versions: { provider: 'v1', clinic: 'c1' } });
  page.change();
  page.$('cs-layout-keep').dispatch('click');
  await settle();
  const saved = JSON.parse(page.sent(0).layout);
  page.$('cs-layout-discard').dispatch('click');
  page.requests[0].resolve(ANSWER({ layout: saved, version: 'v2', clinicVersion: 'c1' }));
  await settle();
  assert.deepEqual(page.told.at(-1), { layout: saved, saved: true });
  assert.equal(page.$('cs-layout-status').textContent, 'Discarded');
});

test('a clinic reset refused because another administrator changed the clinic layout asks to review it and reset again', async () => {
  const page = chartEditor({ versions: { provider: 'v1', clinic: 'c1' } });
  page.$('cs-layout-reset-clinic').dispatch('click');
  await settle();
  page.requests[0].resolve(ANSWER({ layout: START, version: 'v1', clinicVersion: 'c9', status: 409 }));
  await settle();
  assert.equal(page.$('cs-layout-status').textContent, 'Clinic reset refused');
  page.$('cs-layout-status').textContent = '';
  page.$('cs-layout-done').dispatch('click');
  await settle();
  assert.deepEqual(page.closed, [], 'Done stops once');
  assert.equal(page.$('cs-layout-status').textContent, 'Clinic reset refused', 'and names the reset again');
});

test('a clinic save that succeeds after a clinic refusal lets Done leave at once', async () => {
  const page = chartEditor({ versions: { provider: 'v1', clinic: 'c1' } });
  page.$('cs-layout-save-clinic').dispatch('click');
  await settle();
  page.requests[0].resolve(ANSWER({ layout: START, version: 'v1', clinicVersion: 'c9', status: 409 }));
  await settle();
  assert.equal(page.$('cs-layout-status').textContent, 'Clinic changed elsewhere');
  page.$('cs-layout-save-clinic').dispatch('click');
  await settle();
  assert.equal(page.sent(1).basedOn, 'c9');
  page.requests[1].resolve(ANSWER({ layout: START, version: 'v1', clinicVersion: 'c10' }));
  await settle();
  page.$('cs-layout-done').dispatch('click');
  await settle();
  assert.equal(page.closed.length, 1, 'the refusal was resolved by the save');
});

test('a clinic reset that succeeds after a clinic refusal lets Done leave at once', async () => {
  const page = chartEditor({ versions: { provider: 'v1', clinic: 'c1' } });
  page.$('cs-layout-reset-clinic').dispatch('click');
  await settle();
  page.requests[0].resolve(ANSWER({ layout: START, version: 'v1', clinicVersion: 'c9', status: 409 }));
  await settle();
  page.$('cs-layout-reset-clinic').dispatch('click');
  await settle();
  assert.equal(page.sent(1).basedOn, 'c9');
  page.requests[1].resolve(ANSWER({ layout: START, version: 'v1', clinicVersion: '' }));
  await settle();
  page.$('cs-layout-done').dispatch('click');
  await settle();
  assert.equal(page.closed.length, 1, 'the refusal was resolved by the reset');
});

test('a provider save that fails in storage, not as a conflict, keeps the draft for a retry', async () => {
  const page = chartEditor({ versions: { provider: 'v1', clinic: 'c1' } });
  page.change();
  page.$('cs-layout-keep').dispatch('click');
  await settle();
  const draft = JSON.parse(page.sent(0).layout);
  page.requests[0].resolve({ ok: false, status: 500, headers: { get: () => 'text/html' } });
  await settle();
  assert.equal(page.$('cs-layout-status').textContent, 'Not saved');
  assert.deepEqual(page.layout(), draft, 'the draft stays on the page');
  assert.deepEqual(page.told, [], 'and the chart is not given a stored layout');
  page.$('cs-layout-keep').dispatch('click');
  await settle();
  assert.deepEqual(JSON.parse(page.sent(1).layout), draft, 'sent again');
  assert.equal(page.sent(1).basedOn, 'v1');
});

test('from a chart, a clinic save hands the chart the clinic version it stored, so its next editor is not refused', async () => {
  // An administrator who follows the clinic default (no layout of their own) saves it from a chart.
  const page = chartEditor({ versions: { provider: '', clinic: 'c0' } });
  page.change();
  await page.tick();
  page.requests[0].resolve(OK(JSON.parse(page.sent(0).layout)));
  await settle();
  page.$('cs-layout-save-clinic').dispatch('click');
  await settle();
  assert.equal(page.sent(1).whose, 'clinic');
  assert.equal(page.sent(1).basedOn, 'c0');
  page.requests[1].resolve(ANSWER({ layout: JSON.parse(page.sent(1).layout), version: '', clinicVersion: 'c1', source: 'CLINIC' }));
  await settle();
  assert.deepEqual(page.clinicTold, ['c1'], 'the chart\'s next editor stands on the clinic layout just stored');
  page.$('cs-layout-keep').dispatch('click');
  await settle();
  assert.equal(page.sent(2).clinicBasedOn, 'c1', 'and so does a Save from this one');
});

test('from a chart, Discard after a clinic save goes back to the layout that save left the provider with', async () => {
  const page = chartEditor({ versions: { provider: '', clinic: 'c0' }, recordVersions: true });
  page.change();
  await page.tick();
  const draft = JSON.parse(page.sent(0).layout);
  page.requests[0].resolve(OK(draft));
  await settle();
  page.$('cs-layout-save-clinic').dispatch('click');
  await settle();
  page.requests[1].resolve(ANSWER({ layout: draft, version: '', clinicVersion: 'c1', source: 'CLINIC' }));
  await settle();
  page.$('cs-layout-discard').dispatch('click');
  await settle();
  assert.deepEqual(page.told.at(-1), { layout: draft, saved: true, versions: { provider: '', clinic: 'c1' } },
    'the clinic layout now inherited, with its version: not the one it replaced');
});

test('from a chart showing a layout for it alone, a clinic reset hands the chart the reset\'s clinic version', async () => {
  const page = chartEditor({ temporary: true, versions: { provider: '', clinic: 'c0' } });
  page.$('cs-layout-reset-clinic').dispatch('click');
  await settle();
  assert.equal(page.sent(0).basedOn, 'c0');
  page.requests[0].resolve(ANSWER({ layout: { version: 2, right: ['allergies'], sizes: { topRows: 8 } }, version: '',
    clinicVersion: 'c1', source: 'CLINIC' }));
  await settle();
  assert.deepEqual(page.told, [], 'the chart keeps its layout');
  assert.deepEqual(page.clinicTold, ['c1'], 'based on the clinic layout this administrator reset');
});

test('a clinic save refused for another administrator\'s change leaves a draft based on the clinic layout it came from', async () => {
  // The administrator follows clinic default c0 and has a draft for this chart; another administrator
  // replaces the default (c9) first. A personal Save of the draft must still be checked against c0.
  const page = chartEditor({ versions: { provider: '', clinic: 'c0' } });
  page.change();
  await page.tick();
  page.requests[0].resolve(OK(JSON.parse(page.sent(0).layout)));
  await settle();
  page.$('cs-layout-save-clinic').dispatch('click');
  await settle();
  page.requests[1].resolve(ANSWER({ layout: START, version: '', clinicVersion: 'c9', source: 'CLINIC', status: 409 }));
  await settle();
  assert.equal(page.$('cs-layout-status').textContent, 'Clinic changed elsewhere');
  assert.deepEqual(page.clinicTold, [], 'nothing this administrator stored');
  page.$('cs-layout-keep').dispatch('click');
  await settle();
  assert.equal(page.sent(2).whose, 'provider');
  assert.equal(page.sent(2).clinicBasedOn, 'c0', 'refused by the server, not stored as if made from c9');
});

test('a clinic save confirmed again after a refusal is based on the clinic layout the refusal brought', async () => {
  const page = chartEditor({ versions: { provider: '', clinic: 'c0' } });
  page.$('cs-layout-save-clinic').dispatch('click');
  await settle();
  page.requests[0].resolve(ANSWER({ layout: START, version: '', clinicVersion: 'c9', source: 'CLINIC', status: 409 }));
  await settle();
  page.$('cs-layout-save-clinic').dispatch('click');
  await settle();
  assert.equal(page.sent(1).basedOn, 'c9');
  page.requests[1].resolve(ANSWER({ layout: START, version: '', clinicVersion: 'c10', source: 'CLINIC' }));
  await settle();
  page.$('cs-layout-keep').dispatch('click');
  await settle();
  assert.equal(page.sent(2).clinicBasedOn, 'c10', 'stored by this administrator: the draft now stands on it');
});

/** A save whose answer is lost, then a newer change refused with the supplied layout and its source. */
async function lostThenRefused(storedFrom, stored = {}) {
  const page = attach({ versions: { provider: 'v1', clinic: 'c1' } });
  page.change();
  await page.tick();
  const first = JSON.parse(page.sent(0).layout);
  page.requests[0].resolve(Promise.reject(new Error('connection reset')));
  await settle();
  page.change();
  await page.tick();
  page.requests[1].resolve(ANSWER({ layout: storedFrom(first), version: 'v2', clinicVersion: 'c1', ...stored, status: 409 }));
  await settle();
  return { page, first };
}

// The server stores its own form of a layout: here, with a default it filled in.
const SERVER_FORM = (layout) => Object.assign({}, layout, { sizes: Object.assign({ leftWidth: 20 }, layout.sizes) });

test('a save whose lost answer hides that the server stored its own form of the layout is still recognised as this page\'s', async () => {
  const { page, first } = await lostThenRefused(SERVER_FORM);
  assert.equal(page.sent(2).does, 'check', 'the server is asked what the unanswered layout became, storing nothing');
  assert.deepEqual(JSON.parse(page.sent(2).layout), first);
  page.requests[2].resolve(OK(SERVER_FORM(first)));
  await settle();
  assert.equal(page.sent(3).does, 'save', 'sent again');
  assert.equal(page.sent(3).basedOn, 'v2', 'based on the save that was stored after all');
  assert.equal(JSON.parse(page.sent(3).layout).sizes.topRows, 12, 'with the newer edit');
  assert.equal(page.layout().sizes.topRows, 12, 'which the page still shows');
  assert.notEqual(page.$('cs-layout-status').textContent, 'Changed elsewhere');
});

test('a refusal is still another window\'s when the lost save\'s own form differs, or cannot be asked for', async () => {
  for (const answerCheck of [(first) => OK(SERVER_FORM(Object.assign({}, first, { right: [] }))), () => REFUSED]) {
    const { page, first } = await lostThenRefused(SERVER_FORM);
    assert.equal(page.sent(2).does, 'check');
    page.requests[2].resolve(answerCheck(first));
    await settle();
    assert.equal(page.requests.length, 3, 'nothing sent over the stored layout');
    assert.equal(page.$('cs-layout-status').textContent, 'Changed elsewhere');
    assert.deepEqual(page.layout(), SERVER_FORM(first), 'the stored layout is shown');
  }
});

test('from a chart, Discard waits for an in-flight clinic reset and restores the reset clinic layout', async () => {
  const page = chartEditor();
  page.change();
  await page.tick();
  page.requests[0].resolve(OK(JSON.parse(page.sent(0).layout)));
  await settle();
  const toldBefore = page.told.length;

  page.$('cs-layout-reset-clinic').dispatch('click');
  await settle();
  assert.equal(page.sent(1).does, 'reset');
  assert.equal(page.sent(1).whose, 'clinic');

  // Press Discard while the clinic reset is still in flight.
  page.$('cs-layout-discard').dispatch('click');
  await settle();
  assert.equal(page.told.length, toldBefore, 'Discard waits for the in-flight clinic reset before restoring');

  const clinic = { version: 2, right: ['allergies'], sizes: { topRows: 8 } };
  page.requests[1].resolve({
    ok: true,
    headers: { get: () => 'application/json' },
    json: () => Promise.resolve({ layout: clinic, source: 'CLINIC', customised: false })
  });
  await settle();
  assert.deepEqual(page.told[page.told.length - 1], { layout: clinic, saved: true });
  assert.deepEqual(page.layout(), clinic);
});

test('from a chart, Save as clinic default tells the chart saved when the server answers with CLINIC source', async () => {
  const page = chartEditor();
  page.change();
  await page.tick();
  const edited = JSON.parse(page.sent(0).layout);
  page.requests[0].resolve(OK(edited));
  await settle();
  assert.deepEqual(page.told[page.told.length - 1], { layout: edited, saved: false });

  page.$('cs-layout-save-clinic').dispatch('click');
  await settle();
  assert.equal(page.sent(1).does, 'save');
  assert.equal(page.sent(1).whose, 'clinic');
  page.requests[1].resolve({
    ok: true,
    headers: { get: () => 'application/json' },
    json: () => Promise.resolve({ layout: edited, source: 'CLINIC', customised: false })
  });
  await settle();
  assert.deepEqual(page.told[page.told.length - 1], { layout: edited, saved: true });
});

test('from a chart, Save as clinic default does not clear the preview when the provider still has a PROVIDER layout', async () => {
  const page = chartEditor();
  page.change();
  await page.tick();
  const edited = JSON.parse(page.sent(0).layout);
  page.requests[0].resolve(OK(edited));
  await settle();
  const toldBefore = page.told.length;

  page.$('cs-layout-save-clinic').dispatch('click');
  await settle();
  page.requests[1].resolve(OK(START));
  await settle();
  assert.equal(page.told.length, toldBefore, 'chart keeps its temporary preview while provider layout overrides clinic');
});

test('from a chart, Save as clinic default cancels a pending debounced preview check', async () => {
  const page = chartEditor();
  page.change();
  const edited = page.layout();

  // Click Save as clinic default before the 400ms debounce timer fires.
  page.$('cs-layout-save-clinic').dispatch('click');
  await settle();
  assert.equal(page.requests.length, 1);
  assert.equal(page.sent(0).does, 'save');
  assert.equal(page.sent(0).whose, 'clinic');

  page.requests[0].resolve({
    ok: true,
    headers: { get: () => 'application/json' },
    json: () => Promise.resolve({ layout: edited, source: 'CLINIC', customised: false })
  });
  await settle();
  await page.tick();
  await settle();
  assert.equal(page.requests.length, 1, 'cancelled debounce must not send a stale preview check');
  assert.deepEqual(page.told[page.told.length - 1], { layout: edited, saved: true });
});

test('saving a clinic default in Preferences preserves the pending provider autosave', async () => {
  const page = attach({ template: { sample: 'some', from: 'preferences' },
    buttons: ['cs-layout-save-clinic', 'cs-layout-done'] });
  page.change();
  const edited = page.layout();
  page.$('cs-layout-save-clinic').dispatch('click');
  await settle();
  assert.equal(page.sent(0).whose, 'clinic');
  page.requests[0].resolve(OK(START));
  await page.tick();
  page.$('cs-layout-done').dispatch('click');
  await settle();
  assert.equal(page.requests.length, 2);
  assert.equal(page.sent(1).whose, 'provider');
  assert.deepEqual(JSON.parse(page.sent(1).layout), edited);
});

test('a provider override preserves the chart preview check already in flight during a clinic save', async () => {
  const page = chartEditor();
  page.change();
  await page.tick();
  const edited = page.layout();
  page.$('cs-layout-save-clinic').dispatch('click');
  page.requests[0].resolve(OK(edited));
  await settle();
  assert.equal(page.sent(1).whose, 'clinic');
  page.requests[1].resolve(OK(START));
  await settle();
  assert.deepEqual(page.told, [{ layout: edited, saved: false }]);
});

test('a failed clinic default save does not trap Done after Discard', async () => {
  const page = chartEditor();
  page.change();
  page.$('cs-layout-save-clinic').dispatch('click');
  await settle();
  assert.equal(page.sent(0).whose, 'clinic');
  page.requests[0].resolve(REFUSED);
  await settle();
  page.$('cs-layout-done').dispatch('click');
  await settle();
  assert.deepEqual(page.closed, [], 'Done stays blocked immediately after a failed clinic save');
  page.$('cs-layout-discard').dispatch('click');
  await settle();
  page.$('cs-layout-done').dispatch('click');
  await settle();
  assert.deepEqual(page.closed, [true], 'Discard clears the failed clinic save so Done can close');
});

test('a clinic write does not update a replacement chart in the same opener', async () => {
  const opener = { closed: false, ChartSpace: {} };
  const page = attach({ template: { sample: 'some', from: 'echart' }, opener,
    versions: { provider: '', clinic: 'c0' }, buttons: ['cs-layout-save-clinic'] });
  const adopted = [];
  opener.ChartSpace = { adoptClinicVersion: (v) => adopted.push(v), applyLayout() {} };
  page.$('cs-layout-save-clinic').dispatch('click');
  await settle();
  page.requests[0].resolve(ANSWER({ layout: START, version: '', clinicVersion: 'c1', source: 'CLINIC' }));
  await settle();
  assert.deepEqual(adopted, [], 'replacement chart in the opener does not inherit this editor\'s clinic version');
});

test('a refused clinic save does not arm a clinic reset, and a refused clinic reset does not arm a clinic save', async () => {
  const page = chartEditor({ versions: { provider: 'v1', clinic: 'c0' } });
  page.$('cs-layout-save-clinic').dispatch('click');
  await settle();
  page.requests[0].resolve(ANSWER({ layout: START, version: 'v1', clinicVersion: 'c9', status: 409 }));
  await settle();
  page.$('cs-layout-reset-clinic').dispatch('click');
  await settle();
  assert.equal(page.sent(1).does, 'reset');
  assert.equal(page.sent(1).basedOn, 'c0', 'refused clinic save does not confirm c9 for a reset');
  page.requests[1].resolve(ANSWER({ layout: START, version: 'v1', clinicVersion: 'c9', status: 409 }));
  await settle();
  page.$('cs-layout-save-clinic').dispatch('click');
  await settle();
  assert.equal(page.sent(2).does, 'save');
  assert.equal(page.sent(2).basedOn, 'c0', 'refused clinic reset does not confirm c9 for a save');
});

test('a refused clinic reset shows the stored clinic layout when no personal override or draft is on screen', async () => {
  const page = chartEditor({ versions: { provider: '', clinic: 'c0' }, recordVersions: true });
  const newerClinic = { version: 2, left: ['allergies'], sizes: { topRows: 6 } };
  page.$('cs-layout-reset-clinic').dispatch('click');
  await settle();
  page.requests[0].resolve(ANSWER({ layout: newerClinic, version: '', clinicVersion: 'c9', source: 'CLINIC', status: 409 }));
  await settle();
  assert.deepEqual(page.layout(), newerClinic, 'shows the clinic layout now in place so it can be reviewed');
  assert.deepEqual(page.told.at(-1), { layout: newerClinic, saved: true, versions: { provider: '', clinic: 'c9' } });
  assert.equal(page.$('cs-layout-status').textContent, 'Clinic reset refused');
  page.$('cs-layout-reset-clinic').dispatch('click');
  await settle();
  assert.equal(page.sent(1).basedOn, 'c9');
});

test('a refused clinic reset keeps an unsaved chart draft untouched instead of overwriting it', async () => {
  const page = chartEditor({ temporary: true, versions: { provider: '', clinic: 'c0' } });
  const draft = page.layout();
  const newerClinic = { version: 2, left: ['allergies'], sizes: { topRows: 6 } };
  page.$('cs-layout-reset-clinic').dispatch('click');
  await settle();
  page.requests[0].resolve(ANSWER({ layout: newerClinic, version: '', clinicVersion: 'c9', source: 'CLINIC', status: 409 }));
  await settle();
  assert.deepEqual(page.layout(), draft, 'unsaved draft stays on screen');
  assert.deepEqual(page.told, [], 'chart keeps its unsaved preview');
  page.$('cs-layout-discard').dispatch('click');
  await settle();
  assert.deepEqual(page.layout(), newerClinic, 'Discard goes back to the clinic layout now stored');
});

test('from a chart, a refused clinic save preserves a deferred preview so Done still sends it on the second click', async () => {
  const page = chartEditor({ versions: { provider: '', clinic: 'c0' } });
  page.change();
  const edited = page.layout();
  // Save as clinic default before the preview debounce timer fires.
  page.$('cs-layout-save-clinic').dispatch('click');
  await settle();
  assert.equal(page.sent(0).whose, 'clinic');
  page.requests[0].resolve(ANSWER({ layout: START, version: '', clinicVersion: 'c9', source: 'CLINIC', status: 409 }));
  await settle();
  assert.equal(page.$('cs-layout-status').textContent, 'Clinic changed elsewhere', 'conflict message stays visible');
  assert.equal(page.requests.length, 1, 'no immediate preview check overwrites the conflict status');
  page.$('cs-layout-done').dispatch('click');
  await settle();
  assert.deepEqual(page.closed, [], 'first Done stops once for the clinic conflict');
  assert.equal(page.requests.length, 1, 'first blocked Done does not fire a premature preview check');
  // Second Done acknowledges the conflict and sends the deferred chart preview before closing.
  page.$('cs-layout-done').dispatch('click');
  await settle();
  assert.equal(page.requests.length, 2);
  assert.equal(page.sent(1).does, 'check');
  assert.deepEqual(JSON.parse(page.sent(1).layout), edited);
  page.requests[1].resolve(OK(edited));
  await settle();
  assert.deepEqual(page.told.at(-1), { layout: edited, saved: false });
  assert.deepEqual(page.closed, [true]);
});

test('from a chart, Discard after a refused clinic save clears the conflict so Done can leave', async () => {
  const page = chartEditor({ versions: { provider: '', clinic: 'c0' } });
  page.change();
  page.$('cs-layout-save-clinic').dispatch('click');
  await settle();
  page.requests[0].resolve(ANSWER({ layout: START, version: '', clinicVersion: 'c9', source: 'CLINIC', status: 409 }));
  await settle();
  page.$('cs-layout-discard').dispatch('click');
  await settle();
  page.$('cs-layout-done').dispatch('click');
  await settle();
  assert.deepEqual(page.closed, [true], 'Discard clears clinicConflicted so Done closes');
});

test('a lost save matching the clinic layout does not undo a reset in another window', async () => {
  const { page, first } = await lostThenRefused(layout => layout, { source: 'CLINIC', version: '' });
  await page.tick();
  assert.deepEqual(page.requests.map((_, i) => page.sent(i).basedOn), ['v1', 'v1'], 'no retry over the reset');
  assert.equal(page.$('cs-layout-status').textContent, 'Changed elsewhere');
  assert.deepEqual(page.layout(), first);
});

test('a lost save matching a provider preset does not replace that preset with a custom layout', async () => {
  const { page, first } = await lostThenRefused(layout => layout, { source: 'PROVIDER', customised: false });
  assert.equal(page.requests.length, 2, 'no retry over the preset');
  assert.equal(page.$('cs-layout-status').textContent, 'Changed elsewhere');
  assert.deepEqual(page.layout(), first);
});

test('after a conflict a later save in another window cannot be mistaken for the old lost save', async () => {
  const { page, first } = await lostThenRefused(() => ({ ...START, sizes: { topRows: 6 } }));
  assert.equal(page.sent(2).does, 'check');
  page.requests[2].resolve(OK(first));
  await settle();
  assert.equal(page.$('cs-layout-status').textContent, 'Changed elsewhere');

  page.change();
  await page.tick();
  assert.equal(page.sent(3).basedOn, 'v2');
  page.requests[3].resolve(CONFLICT(first, 'v3'));
  await settle();
  assert.equal(page.requests.length, 4, 'the old lost save cannot authorise a retry');
  assert.equal(page.$('cs-layout-status').textContent, 'Changed elsewhere');
});

test('a refused clinic reset shows the built-in default when another administrator already reset the clinic layout', async () => {
  const page = chartEditor({ versions: { provider: '', clinic: 'c1' }, recordVersions: true });
  const builtIn = { version: 2, left: ['allergies'], sizes: { topRows: 6 } };
  page.$('cs-layout-reset-clinic').dispatch('click');
  await settle();
  page.requests[0].resolve(ANSWER({ layout: builtIn, version: '', clinicVersion: '', source: 'BUILT_IN', customised: false, status: 409 }));
  await settle();
  assert.deepEqual(page.layout(), builtIn, 'shows the built-in clinic default now in place');
  assert.deepEqual(page.told.at(-1), { layout: builtIn, saved: true, versions: { provider: '', clinic: '' } });
  assert.equal(page.$('cs-layout-status').textContent, 'Clinic reset refused');
  page.$('cs-layout-reset-clinic').dispatch('click');
  await settle();
  assert.equal(page.sent(1).basedOn, '', 'retry uses the empty built-in clinic version');
});

test('a refused clinic reset to built-in keeps an unsaved chart draft and updates Discard to the built-in default', async () => {
  const page = chartEditor({ temporary: true, versions: { provider: '', clinic: 'c1' } });
  const draft = page.layout();
  const builtIn = { version: 2, left: ['allergies'], sizes: { topRows: 6 } };
  page.$('cs-layout-reset-clinic').dispatch('click');
  await settle();
  page.requests[0].resolve(ANSWER({ layout: builtIn, version: '', clinicVersion: '', source: 'BUILT_IN', customised: false, status: 409 }));
  await settle();
  assert.deepEqual(page.layout(), draft, 'unsaved draft stays on screen');
  assert.deepEqual(page.told, [], 'chart keeps its unsaved preview');
  page.$('cs-layout-discard').dispatch('click');
  await settle();
  assert.deepEqual(page.layout(), builtIn, 'Discard goes back to the built-in default now in place');
});

test('from a chart, Discard while a refused Save brings different widgets keeps the conflict notice across the reload', async () => {
  const stored = new Map();
  const storage = {
    getItem: (k) => (stored.has(k) ? stored.get(k) : null),
    setItem: (k, v) => stored.set(k, String(v)),
    removeItem: (k) => stored.delete(k)
  };
  const opener = { closed: false, ChartSpace: {} };
  const page = attach({ template: { sample: 'some', from: 'echart' }, opener, versions: { provider: 'v1', clinic: 'c1' },
    buttons: ['cs-layout-keep', 'cs-layout-discard'], storage });
  page.$('cs-layout-keep').dispatch('click');
  await settle();
  page.$('cs-layout-discard').dispatch('click');
  const withWidget = { version: 2, right: ['w1'], widgets: { w1: { type: 'photos', title: 'FAKE', settings: {} } } };
  page.requests[0].resolve(CONFLICT(withWidget, 'v9'));
  await settle();
  assert.equal(page.reloaded.length, 1, 'reloads when the stored layout has different widgets');
  assert.equal(stored.get('chartspace.editing.notice'), 'changedElsewhere', 'conflict notice is carried across the reload');

  const after = attach({ template: { sample: 'some', from: 'echart' }, opener, versions: { provider: 'v9', clinic: 'c1' }, storage });
  assert.equal(after.$('cs-layout-status').textContent, 'Changed elsewhere', 'shown once the page is back');
  assert.equal(stored.size, 0);
});
