/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const ROOT = path.join(__dirname, '..');
const jsp = fs.readFileSync(path.join(ROOT, 'src/main/webapp/WEB-INF/jsp/tickler/ticklerMain.jsp'), 'utf8');
const script = fs.readFileSync(path.join(ROOT, 'src/main/webapp/js/tickler/ticklerMain.js'), 'utf8');

// Execute the page's real table setup, filter listener, request/error callbacks and draw callback.
// The table double lets a request remain pending or fail while old, checked rows remain displayed.
function taskList(initialStatus) {
  const actions = [{ hidden: true }, { hidden: true }];
  const listeners = {};
  const status = { value: initialStatus, addEventListener: (event, fn) => { listeners[event] = fn; } };
  const settings = { iDraw: 0 };
  const starters = new Map();
  let options;
  let latest;
  const noop = () => {};
  const table = { ajax: { reload: request } };
  const api = {
    rows: () => ({ nodes: () => [], data: () => ({ each: noop }) }),
    page: { len: () => 50 },
  };
  const chain = { dialog: noop, off: () => chain, on: () => chain, prepend: noop };
  function request() {
    latest = { draw: ++settings.iDraw };
    options.ajax.data(latest);
    settings.oAjaxData = latest;
    return latest;
  }
  const jQuery = selector => selector === '#ticklerResults'
    ? { DataTable(config) { options = config; request(); return table; } }
    : chain;
  class BroadcastChannel { close() {} }
  vm.runInNewContext(script, {
    jQuery,
    BroadcastChannel,
    window: { addEventListener: noop, location: { reload: noop } },
    document: {
      createElement: () => ({ className: '', textContent: '' }),
      getElementById: id => id === 'ticklerview' ? status : null,
      querySelector: () => ({ value: '0' }),
      querySelectorAll: selector => selector === '.status-action-live' ? actions : [],
    },
    carlosPage: {
      opener: () => null,
      start(name, fn) { starters.set(name, fn); },
      on: noop,
    },
    localStorage: { getItem: () => null, setItem: noop },
    console: { error: noop, warn: noop },
  });
  assert.ok(starters.has('tickler.main'), 'ticklerMain.js must register tickler.main');
  starters.get('tickler.main')({
    dataset: {
      settings: JSON.stringify({
        contextPath: '/carlos',
        refreshChannelScope: 'all',
        messages: {
          allLabs: 'All',
          tooltipEdit: 'Edit',
          tooltipAddNote: 'Note',
          errorLoadFailed: 'Failed',
        },
      }),
    },
  });
  return {
    hidden: () => actions.every(action => action.hidden),
    visible: () => actions.every(action => !action.hidden),
    pending: () => latest,
    change(value) { status.value = value; listeners.change(); return latest; },
    reload: request,
    // DataTables calls drawCallback after accepting and rendering a server response.
    draw(response = latest, extra = {}) {
      settings.json = { draw: response.draw, data: [], ...extra };
      options.drawCallback.call({ api: () => api }, settings);
    },
    fail() { options.ajax.error({ status: 503 }, 'error', 'Service Unavailable'); },
  };
}

test('ticklerMain.jsp starts status actions hidden and loads ticklerMain.js', () => {
  assert.ok(jsp.includes('/js/tickler/ticklerMain.js'));
  const buttons = [...jsp.matchAll(/<input\b[^>]*class="[^"]*status-action-live[^"]*"[^>]*>/g)];
  assert.equal(buttons.length, 2, 'Complete and Delete must share the status-action-live class');
  for (const [tag] of buttons) assert.match(tag, /\bhidden\b/);
});

for (const status of ['A', 'C']) {
  test(`initial ${status} actions wait for the first successful draw`, () => {
    const list = taskList(status);
    assert.ok(list.hidden(), 'Actions must be hidden while the first request is pending');
    list.draw();
    assert.ok(list.visible());
  });

  test(`Deleted to ${status} cannot act on retained rows during a delayed or failed reload`, () => {
    const list = taskList('D');
    list.draw();
    const pending = list.change(status);
    assert.ok(list.hidden(), 'Checked Deleted rows remain displayed until the response draws');
    list.fail();
    assert.ok(list.hidden(), 'A failed request leaves the old Deleted rows displayed');
    list.reload();
    list.draw(pending);
    assert.ok(list.hidden(), 'An earlier response must not reveal actions during the retry');
    list.draw();
    assert.ok(list.visible());
  });
}

test('Deleted keeps actions hidden after its successful draw', () => {
  const list = taskList('A');
  list.draw();
  list.change('D');
  assert.ok(list.hidden());
  list.draw();
  assert.ok(list.hidden());
});

test('rapid status changes only reveal actions for the latest request', () => {
  const list = taskList('D');
  list.draw();
  const earlier = list.change('A');
  list.change('C');
  list.draw(earlier);
  assert.ok(list.hidden());
  list.draw();
  assert.ok(list.visible());
});

test('search, paging and popup reloads also hide actions until a successful draw', () => {
  const list = taskList('A');
  list.draw();
  list.reload();
  assert.ok(list.hidden());
  list.fail();
  assert.ok(list.hidden());
  list.reload();
  list.draw();
  assert.ok(list.visible());
});

test('an error payload cannot reveal actions even when its draw matches', () => {
  const list = taskList('A');
  list.draw(list.pending(), { error: 'Unable to load tasks' });
  assert.ok(list.hidden());
});
