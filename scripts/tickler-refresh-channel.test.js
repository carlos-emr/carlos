/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

// The task list's shipped refresh listener: a popup save is broadcast and the list reloads once
// (#4993). Chromium refuses unload listeners, so the list closes its channel on pagehide, and a page
// restored from the back/forward cache reopens it and catches up on a save it missed (#6346).
const ROOT = path.join(__dirname, '..');
const jsp = fs.readFileSync(path.join(ROOT, 'src/main/webapp/WEB-INF/jsp/tickler/ticklerMain.jsp'), 'utf8');
const script = fs.readFileSync(path.join(ROOT, 'src/main/webapp/js/tickler/ticklerMain.js'), 'utf8');
const assembler = fs.readFileSync(
  path.join(ROOT, 'src/main/java/io/github/carlos_emr/carlos/tickler/pageUtil/TicklerMainViewModelAssembler.java'), 'utf8',
);

function taskList() {
  const channels = [];
  const listeners = {};
  const list = { reloads: 0, pageReloads: 0 };
  const starters = new Map();
  const noop = () => {};
  const chain = { dialog: noop, off: () => chain, on: () => chain, prepend: noop };
  const jQuery = selector => selector === '#ticklerResults'
    ? { DataTable: () => ({ ajax: { reload: () => { list.reloads++; } } }) }
    : chain;
  class Channel {
    constructor(name) { this.name = name; this.closed = false; channels.push(this); }
    close() { this.closed = true; }
  }
  vm.runInNewContext(script, {
    BroadcastChannel: Channel,
    jQuery,
    document: {
      getElementById: () => null,
      querySelector: () => null,
      querySelectorAll: () => [],
    },
    localStorage: { getItem: () => null, setItem: noop },
    window: {
      location: { reload: () => { list.pageReloads++; } },
      addEventListener: (type, listener) => { (listeners[type] ||= []).push(listener); },
    },
    carlosPage: {
      opener: () => null,
      start(name, fn) { starters.set(name, fn); },
      on: noop,
    },
    console: { error: noop, warn: noop },
  });
  assert.ok(starters.has('tickler.main'), 'ticklerMain.js must register tickler.main');
  starters.get('tickler.main')({
    dataset: { settings: JSON.stringify({ refreshChannelScope: 'all', messages: {} }) },
  });
  const open = () => channels.filter(channel => !channel.closed);
  return {
    list, listeners, open,
    dispatch: (type, event) => (listeners[type] || []).forEach(listener => listener(event)),
    // A closed channel receives nothing, exactly as a real BroadcastChannel.
    save: () => open().forEach(channel => channel.onmessage({ data: { action: 'refresh' } })),
  };
}

test('ticklerMain.jsp wires refreshChannelScope from the assembler into ticklerMain.js', () => {
  assert.ok(jsp.includes('/js/tickler/ticklerMain.js'));
  assert.match(jsp, /data-settings="\$\{carlos:forJsonAttribute\(page\.settings\)\}"/);
  assert.ok(assembler.includes('String refreshChannelScope = hasDemoView ? demographicNo : "all";'));
});

test('the task list registers no unload listener and reloads once per save on its one channel', () => {
  const page = taskList();
  assert.deepEqual(Object.keys(page.listeners).sort(), ['pagehide', 'pageshow']);
  assert.deepEqual(page.open().map(channel => channel.name), ['carlos_tickler_refresh_all']);
  page.save();
  assert.deepEqual(page.list, { reloads: 1, pageReloads: 0 });
});

test('pagehide closes the channel, so a hidden list takes no save', () => {
  const page = taskList();
  page.dispatch('pagehide', { persisted: true });
  assert.equal(page.open().length, 0);
  page.save();
  assert.deepEqual(page.list, { reloads: 0, pageReloads: 0 });
});

test('a list restored from the back/forward cache reopens one channel and reloads once', () => {
  const page = taskList();
  page.dispatch('pagehide', { persisted: true });
  page.dispatch('pageshow', { persisted: true });
  assert.deepEqual(page.open().map(channel => channel.name), ['carlos_tickler_refresh_all']);
  assert.deepEqual(page.list, { reloads: 1, pageReloads: 0 });
  page.save();
  assert.deepEqual(page.list, { reloads: 2, pageReloads: 0 });
});

test('a pageshow that restores nothing opens no second channel and does not reload', () => {
  const page = taskList();
  page.dispatch('pageshow', { persisted: false });
  page.dispatch('pageshow', { persisted: true });
  assert.equal(page.open().length, 1);
  page.save();
  assert.deepEqual(page.list, { reloads: 1, pageReloads: 0 });
});
