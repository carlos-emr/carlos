/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * Schedule Workspace (#7452): the legacy schedule's Alt+letter and Ctrl+Q shortcuts and the "*"
 * reason toggle. They must answer the keys the legacy pages answer, never fire while the user
 * types, and open only CARLOS addresses (the clinic's resource and help pages excepted).
 */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const shortcuts = require('../src/main/webapp/js/schedule-workspace/workspace-shortcuts');

const LIST = [
  {kind: 'admin', keyCode: 65, url: '/carlos/administration'},
  {kind: 'billing', keyCode: 66, url: '/carlos/billing/CA/ON/ViewBillingReportCenter?displaymode=billreport', height: 600,
    width: 1024, monthOnly: true},
  {kind: 'calendar', keyCode: 67},
  {kind: 'resources', keyCode: 69, url: 'https://clinic.example/resources', height: 550, width: 687},
  {kind: 'today', keyCode: 84},
  {kind: 'viewall', keyCode: 86},
  {kind: 'logout', keyCode: 81}
];
const key = (extra = {}) => Object.assign({keyCode: 0, code: '', key: '', altKey: false, ctrlKey: false, metaKey: false,
  shiftKey: false, defaultPrevented: false, isComposing: false, repeat: false}, extra);

test('match answers Alt with the shortcut key and Ctrl+Q for logout', () => {
  assert.equal(shortcuts.match(key({keyCode: 65, altKey: true}), LIST, 'day').kind, 'admin');
  assert.equal(shortcuts.match(key({keyCode: 84, altKey: true, shiftKey: true}), LIST, 'day').kind, 'today');
  assert.equal(shortcuts.match(key({keyCode: 81, ctrlKey: true}), LIST, 'day').kind, 'logout');
  assert.equal(shortcuts.match(key({keyCode: 81, altKey: true}), LIST, 'day'), null, 'Alt+Q is not logout');
  assert.equal(shortcuts.match(key({keyCode: 65, ctrlKey: true}), LIST, 'day'), null, 'Ctrl+A stays select-all');
  assert.equal(shortcuts.match(key({keyCode: 65}), LIST, 'day'), null);
  assert.equal(shortcuts.match(key({keyCode: 65, altKey: true, ctrlKey: true}), LIST, 'day'), null, 'AltGr is not a shortcut');
  assert.equal(shortcuts.match(key({keyCode: 65, altKey: true, metaKey: true}), LIST, 'day'), null);
  assert.equal(shortcuts.match(key({keyCode: 90, altKey: true}), LIST, 'day'), null);
});

test('match leaves alone a key already handled, being composed or held down', () => {
  for (const extra of [{defaultPrevented: true}, {isComposing: true}, {repeat: true}]) {
    assert.equal(shortcuts.match(key(Object.assign({keyCode: 65, altKey: true}, extra)), LIST, 'day'), null,
      JSON.stringify(extra));
  }
  assert.equal(shortcuts.match(null, LIST, 'day'), null);
  assert.equal(shortcuts.match(key({keyCode: 65, altKey: true}), null, 'day'), null);
});

test('Billing answers only on the month view, as on the legacy month sheet', () => {
  assert.equal(shortcuts.match(key({keyCode: 66, altKey: true}), LIST, 'day'), null);
  assert.equal(shortcuts.match(key({keyCode: 66, altKey: true}), LIST, 'month').kind, 'billing');
});

test('keyCodeOf falls back to the physical key when the browser gives no code', () => {
  assert.equal(shortcuts.keyCodeOf({keyCode: 77}), 77);
  assert.equal(shortcuts.keyCodeOf({keyCode: 0, code: 'KeyM'}), 77);
  assert.equal(shortcuts.keyCodeOf({code: 'Digit1'}), 0);
});

test('isTyping recognises the fields a user types in', () => {
  const el = (tagName, extra = {}) => Object.assign({nodeType: 1, tagName}, extra);
  for (const target of [el('INPUT'), el('INPUT', {type: 'search'}), el('INPUT', {type: 'number'}), el('TEXTAREA'),
    el('DIV', {isContentEditable: true})]) {
    assert.equal(shortcuts.isTyping(target), true, JSON.stringify(target));
  }
  for (const target of [el('BUTTON'), el('INPUT', {type: 'checkbox'}), el('INPUT', {type: 'button'}), el('A'), el('BODY'), el('SELECT'),
    null, {nodeType: 9}]) {
    assert.equal(shortcuts.isTyping(target), false, JSON.stringify(target));
  }
});

test('the reason key is a bare "*"', () => {
  assert.equal(shortcuts.isReasonKey(key({key: '*', shiftKey: true})), true);
  assert.equal(shortcuts.isReasonKey(key({key: '*'})), true);
  for (const extra of [{altKey: true}, {ctrlKey: true}, {metaKey: true}, {defaultPrevented: true}, {isComposing: true},
    {repeat: true}]) {
    assert.equal(shortcuts.isReasonKey(key(Object.assign({key: '*'}, extra))), false, JSON.stringify(extra));
  }
  assert.equal(shortcuts.isReasonKey(key({key: '8', shiftKey: true})), false);
});

test('openable allows CARLOS addresses, and outside addresses only for the resource and help pages', () => {
  assert.equal(shortcuts.openable({kind: 'admin', url: '/carlos/administration'}, '/carlos'), true);
  assert.equal(shortcuts.openable({kind: 'admin', url: '/other/administration'}, '/carlos'), false);
  assert.equal(shortcuts.openable({kind: 'admin', url: 'https://evil.example/'}, '/carlos'), false);
  assert.equal(shortcuts.openable({kind: 'resources', url: 'https://clinic.example/r'}, '/carlos'), true);
  assert.equal(shortcuts.openable({kind: 'help', url: 'http://clinic.example/h'}, '/carlos'), true);
  assert.equal(shortcuts.openable({kind: 'help', url: '/clinic-help/'}, '/carlos'), true, 'elsewhere on the clinic\'s server');
  assert.equal(shortcuts.openable({kind: 'resources', url: '/\\evil.example/r'}, '/carlos'), false);
  assert.equal(shortcuts.openable({kind: 'help', url: 'javascript:alert(1)'}, '/carlos'), false);
  assert.equal(shortcuts.openable({kind: 'help', url: '//evil.example/h'}, '/carlos'), false);
  assert.equal(shortcuts.openable({kind: 'help', url: ''}, '/carlos'), false);
  assert.equal(shortcuts.openable({kind: 'help', url: 'null'}, '/carlos'), false);
});

function page() {
  const listeners = [];
  return {
    listeners,
    addEventListener(type, listener) {listeners.push([type, listener]);},
    removeEventListener(type, listener) {
      const index = listeners.findIndex(entry => entry[0] === type && entry[1] === listener);
      if (index !== -1) listeners.splice(index, 1);
    },
    press(event) {
      let prevented = false;
      const full = Object.assign(key(event), {preventDefault() {prevented = true;}, stopPropagation() {}});
      listeners.filter(entry => entry[0] === 'keydown').forEach(entry => entry[1](full));
      return prevented;
    }
  };
}

test('install runs the page actions and opens addresses through the legacy popup helpers', () => {
  const calls = [];
  const doc = page();
  const saved = {document: globalThis.document, newWindow: globalThis.newWindow, popupOscarRx: globalThis.popupOscarRx};
  globalThis.document = doc;
  globalThis.newWindow = (url, name) => calls.push(['newWindow', url, name]);
  globalThis.popupOscarRx = (height, width, url) => calls.push(['popupOscarRx', height, width, url]);
  let mode = 'day';
  try {
    const actions = {mode: () => mode, toggleReasons: () => calls.push(['reasons'])};
    for (const name of shortcuts.ACTIONS) actions[name] = () => calls.push([name]);
    const installed = shortcuts.install({config: {contextPath: '/carlos', shortcuts: LIST, toggleReasonByProvider: true}, actions});
    assert.equal(doc.press({keyCode: 65, altKey: true}), true);
    assert.equal(doc.press({keyCode: 69, altKey: true}), true);
    assert.equal(doc.press({keyCode: 86, altKey: true}), true);
    assert.equal(doc.press({keyCode: 81, ctrlKey: true}), true);
    assert.equal(doc.press({keyCode: 66, altKey: true}), false, 'no Billing on the day sheet');
    mode = 'month';
    assert.equal(doc.press({keyCode: 66, altKey: true}), true);
    assert.equal(doc.press({key: '*', shiftKey: true}), true);
    assert.equal(doc.press({keyCode: 65, altKey: true, target: {nodeType: 1, tagName: 'INPUT', type: 'text'}}), false);
    assert.equal(doc.press({key: '*', target: {nodeType: 1, tagName: 'TEXTAREA'}}), false);
    const list = {nodeType: 1, tagName: 'SELECT'};
    assert.equal(doc.press({keyCode: 86, altKey: true, target: list}), true, 'the group list keeps the focus after a choice');
    assert.equal(doc.press({key: '*', target: list}), false, 'a plain character finds an entry of the list');
    installed.remove();
    assert.equal(doc.press({keyCode: 65, altKey: true}), false);
  } finally {
    for (const [name, value] of Object.entries(saved)) {
      if (value === undefined) delete globalThis[name];
      else globalThis[name] = value;
    }
  }
  assert.deepEqual(calls, [
    ['newWindow', '/carlos/administration', 'admin'],
    ['popupOscarRx', 550, 687, 'https://clinic.example/resources'],
    ['viewall'],
    ['logout'],
    ['popupOscarRx', 600, 1024, '/carlos/billing/CA/ON/ViewBillingReportCenter?displaymode=billreport'],
    ['reasons'],
    ['viewall']
  ]);
});

test('install leaves "*" alone when the clinic does not let providers toggle reasons', () => {
  const doc = page();
  const saved = globalThis.document;
  globalThis.document = doc;
  try {
    let toggled = false;
    shortcuts.install({config: {contextPath: '/carlos', shortcuts: [], toggleReasonByProvider: false},
      actions: {mode: () => 'day', toggleReasons: () => {toggled = true;}}});
    assert.equal(doc.press({key: '*'}), false);
    assert.equal(toggled, false);
  } finally {
    if (saved === undefined) delete globalThis.document;
    else globalThis.document = saved;
  }
});
