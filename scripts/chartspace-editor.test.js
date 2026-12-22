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

const settle = async () => {
  for (let i = 0; i < 6; i++) {
    await new Promise((resolve) => setImmediate(resolve));
  }
};

/**
 * Attaches the editor to a minimal page on the fake DOM. Requests wait in a queue the test answers;
 * the save timer runs only when the test says so.
 */
function attach({ template, buttons = [], opener, extra } = {}) {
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
  const closed = [];
  const reloaded = [];
  const win = {
    document: doc,
    URLSearchParams,
    sessionStorage: { getItem: () => null, setItem() {}, removeItem() {} },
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
    chart.applyLayout = (json, saved, keys) => {
      temporary = !saved;
      const message = { layout: JSON.parse(json), saved };
      if (keys !== undefined) {
        message.widgetKeys = JSON.parse(keys);
      }
      told.push(message);
    };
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
      canSaveClinic: true, contextPath: '/carlos', i18n: { edit: { saving: 'Saving', saved: 'Saved', saveFailed: 'Not saved' } }, layout: START, template },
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
    sent: (i) => Object.fromEntries(requests[i].init.body),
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
  assert.equal(page.sent(1).method, 'reset');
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
  assert.equal(page.sent(0).method, 'check');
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
  assert.equal(page.sent(0).method, 'check');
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
  assert.equal(page.sent(0).method, 'reset');
  page.change();
  await page.tick();
  assert.equal(page.requests.length, 1, 'the save waits for Reset, so it cannot be overwritten by it');
  page.requests[0].resolve(OK({ version: 2, left: ['allergies'] }));
  await settle();
  assert.equal(page.requests.length, 2);
  assert.equal(page.sent(1).method, 'save');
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
  assert.equal(page.sent(0).method, 'check');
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
  assert.equal(page.sent(1).method, 'save');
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
  assert.equal(page.sent(1).method, 'reset');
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
  assert.match(page.requests[0].url, /widgetOptions\?list=measurements$/);
  assert.equal(page.sent(1).method, 'check');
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
  assert.equal(page.sent(0).method, 'save');
  adder.close();
  page.change();
  page.requests[0].resolve(OK(JSON.parse(page.sent(0).layout)));
  await settle();
  assert.deepEqual(page.reloaded, [], 'the later change is not cut off by a reload');
  await page.tick();
  assert.equal(page.requests.length, 2, 'and is saved');
  assert.equal(JSON.parse(page.sent(1).layout).sizes.topRows, 11);
});

function chartEditor({ temporary = false } = {}) {
  return attach({ template: { sample: 'some', from: 'echart' }, opener: { closed: false, ChartSpace: { temporary } },
    buttons: ['cs-layout-keep', 'cs-layout-done', 'cs-layout-discard', 'cs-layout-save-clinic', 'cs-layout-reset-clinic'] });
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
  assert.equal(page.sent(0).method, 'save');
  assert.deepEqual(page.closed, []);
  page.requests[0].resolve(OK(START));
  await settle();
  assert.equal(page.sent(1).method, 'reset');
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
  assert.equal(page.sent(0).method, 'save');
  assert.equal(page.sent(0).scope, 'provider');
  const saved = JSON.parse(page.sent(0).layout);
  assert.equal(saved.sizes.topRows, 11);
  page.requests[0].resolve(OK(saved));
  await settle();
  assert.equal(page.requests.length, 2);
  assert.equal(page.sent(1).method, 'reset');
  assert.equal(page.sent(1).scope, 'clinic');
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
  assert.equal(page.sent(1).method, 'reset');
  // The server answers with what it holds: the first save, not the change still to be sent.
  page.requests[1].resolve(OK(first));
  await settle();
  assert.equal(page.layout().sizes.topRows, 12, 'the reset\'s answer is not drawn over the newer change');
  assert.equal(page.requests.length, 3);
  assert.equal(page.sent(2).method, 'save');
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
  assert.equal(page.sent(1).method, 'reset');
  page.requests[1].resolve(OK(START));
  await settle();
  assert.equal(page.layout().sizes.topRows, 11, 'the unsaved change stays on the page');
  page.$('cs-layout-done').dispatch('click');
  await settle();
  assert.equal(page.requests.length, 3, 'Done sends the change that failed');
  assert.equal(page.sent(2).method, 'save');
  assert.equal(page.sent(2).scope, 'provider');
  assert.equal(JSON.parse(page.sent(2).layout).sizes.topRows, 11);
});

test('from a chart, resetting the clinic default keeps the chart\'s unsaved preview, and Save stores it', async () => {
  const page = chartEditor();
  page.change();
  page.$('cs-layout-reset-clinic').dispatch('click');
  await settle();
  assert.equal(page.sent(0).method, 'check', 'the change waiting for its timer is shown on the chart first');
  const preview = JSON.parse(page.sent(0).layout);
  assert.equal(preview.sizes.topRows, 11);
  page.requests[0].resolve(OK(preview));
  await settle();
  assert.deepEqual(page.told, [{ layout: preview, saved: false }]);
  assert.equal(page.sent(1).method, 'reset');
  assert.equal(page.sent(1).scope, 'clinic');
  // The provider's saved layout, which is not what the chart shows.
  page.requests[1].resolve(OK(START));
  await settle();
  assert.equal(page.layout().sizes.topRows, 11, 'the editor still shows what the chart shows');
  assert.equal(page.told.length, 1, 'and the chart is not told anything else');
  page.$('cs-layout-keep').dispatch('click');
  await settle();
  assert.equal(page.sent(2).method, 'save');
  assert.equal(page.sent(2).scope, 'provider');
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
  assert.equal(page.sent(0).method, 'reset');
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
  assert.equal(page.sent(1).method, 'save');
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
  assert.equal(page.sent(0).method, 'save');
  page.requests[0].resolve(REFUSED);
  await settle();
  assert.equal(page.$('cs-layout-status').textContent, 'Not saved');
  // A later change is checked for the chart alone: that it was checked saves nothing.
  page.change();
  await page.tick();
  assert.equal(page.sent(1).method, 'check');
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
  assert.equal(page.sent(2).method, 'save');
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
  assert.equal(page.sent(0).method, 'reset');
  assert.equal(page.sent(0).scope, 'clinic');
  page.requests[0].resolve(OK(START));
  await settle();
  assert.equal(page.requests.length, 2);
  assert.equal(page.sent(1).method, 'save');
  assert.equal(page.sent(1).scope, 'clinic');
  assert.deepEqual(JSON.parse(page.sent(1).layout), START, 'not the change made after it was pressed');
  assert.deepEqual(page.closed, [], 'Done waits for the clinic save');
  page.requests[1].resolve(OK(START));
  await settle();
  // Done also sent the change still waiting (checked for the chart alone), after the clinic save.
  assert.equal(page.sent(2).method, 'check');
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
    assert.equal(page.sent(0).method, operation);
    page.requests[0].resolve(REFUSED);
    await settle();
    assert.deepEqual(page.closed, [], operation);
    assert.equal(page.$('cs-layout-status').textContent, 'Not saved');
    assert.equal(page.$('cs-layout-done').disabled, false);
    page.change();
    page.$('cs-layout-done').dispatch('click');
    await settle();
    assert.equal(page.sent(1).method, 'save');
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

test('from a chart, Discard waits for an in-flight clinic reset and restores the reset clinic layout', async () => {
  const page = chartEditor();
  page.change();
  await page.tick();
  page.requests[0].resolve(OK(JSON.parse(page.sent(0).layout)));
  await settle();
  const toldBefore = page.told.length;

  page.$('cs-layout-reset-clinic').dispatch('click');
  await settle();
  assert.equal(page.sent(1).method, 'reset');
  assert.equal(page.sent(1).scope, 'clinic');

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
  assert.equal(page.sent(1).method, 'save');
  assert.equal(page.sent(1).scope, 'clinic');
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
  assert.equal(page.sent(0).method, 'save');
  assert.equal(page.sent(0).scope, 'clinic');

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
  assert.equal(page.sent(0).scope, 'clinic');
  page.requests[0].resolve(OK(START));
  await page.tick();
  page.$('cs-layout-done').dispatch('click');
  await settle();
  assert.equal(page.requests.length, 2);
  assert.equal(page.sent(1).scope, 'provider');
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
  assert.equal(page.sent(1).scope, 'clinic');
  page.requests[1].resolve(OK(START));
  await settle();
  assert.deepEqual(page.told, [{ layout: edited, saved: false }]);
});

test('a failed clinic default save does not trap Done after Discard', async () => {
  const page = chartEditor();
  page.change();
  page.$('cs-layout-save-clinic').dispatch('click');
  await settle();
  assert.equal(page.sent(0).scope, 'clinic');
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
