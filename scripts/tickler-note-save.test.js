/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');
const {assertTicklerFailureDialog, ticklerFailureDiagnostics} = require('./get-reject-chart-notes-playwright-checks');

const english = fs.readFileSync(path.join(__dirname, '../src/main/resources/oscarResources_en.properties'), 'utf8');
const saveFailure = english.match(/^tickler\.ticklerMain\.errorNoteSaveFailed=(.+)$/m)?.[1];
assert.ok(saveFailure, 'The shipping tickler note failure translation is missing');

const ROOT = path.join(__dirname, '..');
const carlosPageJs = fs.readFileSync(path.join(ROOT, 'src/main/webapp/js/carlosPage.js'), 'utf8');
const PAGES = {
  'ticklerMain.jsp': {
    script: 'ticklerMain.js',
    startName: 'tickler.main',
    assembler: 'TicklerMainViewModelAssembler.java',
    settings: {
      contextPath: '/carlos',
      noteSaveUrl: '/carlos/CaseManagementEntryTicklerNoteSave',
      refreshChannelScope: 'all',
      messages: { errorNoteSaveFailed: saveFailure },
    },
  },
  'ticklerDemoMain.jsp': {
    script: 'ticklerDemoMain.js',
    startName: 'tickler.demoMain',
    assembler: 'TicklerDemoMainViewModelAssembler.java',
    settings: {
      contextPath: '/carlos',
      parentAjaxId: '',
      updateParent: 'false',
      noteSaveUrl: '/carlos/CaseManagementEntryTicklerNoteSave',
      noteSaveFailedText: saveFailure,
    },
  },
};

async function dialog(file, status) {
  const meta = PAGES[file];
  const jsp = fs.readFileSync(path.join(ROOT, 'src/main/webapp/WEB-INF/jsp/tickler', file), 'utf8');
  const script = fs.readFileSync(path.join(ROOT, 'src/main/webapp/js/tickler', meta.script), 'utf8');
  const assembler = fs.readFileSync(
    path.join(ROOT, 'src/main/java/io/github/carlos_emr/carlos/tickler/pageUtil', meta.assembler), 'utf8',
  );
  assert.ok(jsp.includes('/share/javascript/carlosCsrfForm.js'), `${file} must load carlosCsrfForm.js`);
  assert.ok(jsp.includes('/js/carlosPage.js'), `${file} must load carlosPage.js`);
  assert.ok(jsp.includes(`/js/tickler/${meta.script}`), `${file} must load ${meta.script}`);
  assert.ok(jsp.includes(`data-start="${meta.startName}"`), `${file} must start ${meta.startName}`);
  assert.match(jsp, /data-settings="\$\{carlos:forJsonAttribute\(page\.settings\)\}"/);
  assert.ok(jsp.includes('data-on-click="tickler.saveNote"'), `${file} must bind tickler.saveNote`);
  assert.ok(assembler.includes('"/CaseManagementEntryTicklerNoteSave"'), `${meta.assembler} must supply noteSaveUrl`);
  assert.ok(assembler.includes('LocaleUtils.getMessage(locale, "tickler.ticklerMain.errorNoteSaveFailed")'),
    `${meta.assembler} must supply errorNoteSaveFailed`);

  const inputs = {
    tickler_note: {value: 'Unsaved H&P + retained clinical text'},
    tickler_note_noteId: {value: '17'}, tickler_note_demographicNo: {value: '101'},
    tickler_note_ticklerNo: {value: '44'},
  };
  const state = {closed: 0, alerts: [], requests: []};
  const noop = () => {};
  const chain = {dialog: noop, off: () => chain, on: () => chain, prepend: noop};
  const jquery = selector => selector === '#note-form'
    ? {dialog(operation) {
      if (operation === 'close') {
        assert.equal(selector, '#note-form');
        state.closed++;
      }
    }}
    : selector === '#ticklerResults'
      ? {DataTable: () => ({ajax: {reload: noop}})}
      : chain;
  const starters = new Map();
  const clickHandlers = new Map();
  class Element {}
  class BroadcastChannel { close() {} }
  const window = {
    addEventListener: noop,
    location: {origin: 'https://example.test', reload: noop},
    opener: null,
    CarlosCsrf: {token: async () => 'test-csrf-token'},
  };
  window.window = window;
  window.parent = window;
  const context = {
    window,
    Element,
    BroadcastChannel,
    Blob,
    FormData,
    File: globalThis.File || class File {},
    URL,
    URLSearchParams,
    performance: {getEntriesByType: () => []},
    localStorage: {getItem: () => null, setItem: noop},
    jQuery: jquery,
    console: {error: noop, warn: noop},
    setTimeout,
    alert: value => state.alerts.push(value),
    document: {
      readyState: 'loading',
      addEventListener: noop,
      getElementById: id => inputs[id] || null,
      querySelector: () => null,
      querySelectorAll: () => [],
    },
    fetch: async (url, options) => {
      state.requests.push({url, options});
      if (status === 0) throw new TypeError('Failed to fetch');
      return {ok: status === 200, status, redirected: false, url: 'https://example.test' + url};
    },
  };
  vm.createContext(context);
  vm.runInContext(carlosPageJs, context);
  const realStart = context.window.carlosPage.start;
  const realOn = context.window.carlosPage.on;
  context.window.carlosPage = Object.freeze({
    ...context.window.carlosPage,
    start(name, fn) { starters.set(name, fn); return realStart(name, fn); },
    on(type, map) {
      if (type === 'click') {
        for (const [name, fn] of Object.entries(map)) clickHandlers.set(name, fn);
      }
      return realOn(type, map);
    },
  });
  context.carlosPage = context.window.carlosPage;
  vm.runInContext(script, context);
  starters.get(meta.startName)({dataset: {settings: JSON.stringify(meta.settings)}});
  clickHandlers.get('tickler.saveNote')();
  for (let i = 0; i < 10 && state.closed === 0 && state.alerts.length === 0; i += 1) {
    await new Promise(resolve => setImmediate(resolve));
  }
  await new Promise(resolve => setImmediate(resolve));
  return {state, inputs};
}

for (const file of ['ticklerMain.jsp', 'ticklerDemoMain.jsp']) {
  test(`${file} closes only after its POST is acknowledged`, async () => {
    const {state, inputs} = await dialog(file, 200);
    assert.equal(state.closed, 1);
    assert.deepEqual(state.alerts, []);
    assert.equal(state.requests.length, 1);
    const request = state.requests[0];
    assert.equal(request.options.method, 'POST');
    assert.equal(request.url, '/carlos/CaseManagementEntryTicklerNoteSave');
    assert.equal(request.options.headers['CSRF-TOKEN'], 'test-csrf-token');
    assert.equal(request.options.headers['X-Requested-With'], 'XMLHttpRequest');
    assert.equal(request.options.body.has('method'), false);
    assert.equal(request.options.body.get('value'), inputs.tickler_note.value);
    assert.equal(request.options.body.get('demographicNo'), '101');
    assert.equal(request.options.body.get('ticklerNo'), '44');
    assert.equal(request.options.body.get('noteId'), '17');
  });

  for (const status of [0, 403, 500]) {
    test(`${file} retains its open editor and exact text after HTTP ${status}`, async () => {
      const {state, inputs} = await dialog(file, status);
      assert.equal(state.requests.length, 1);
      assert.equal(state.requests[0].options.method, 'POST');
      assert.equal(state.requests[0].url, '/carlos/CaseManagementEntryTicklerNoteSave');
      assert.equal(state.closed, 0);
      assert.equal(inputs.tickler_note.value, 'Unsaved H&P + retained clinical text');
      assert.equal(state.alerts.length, 1);
      assert.equal(state.alerts[0], saveFailure);
      assertTicklerFailureDialog([{type: 'alert', text: state.alerts[0]}], file);
    });
  }
}

for (const [label, dialogs] of [
  ['missing', []],
  ['duplicate', [{type: 'alert', text: saveFailure}, {type: 'alert', text: saveFailure}]],
  ['wrong type', [{type: 'confirm', text: saveFailure}]],
  ['wrong message', [{type: 'alert', text: 'A different error'}]],
]) {
  test(`the failure probe refuses a ${label} alert`, () => {
    assert.throws(() => assertTicklerFailureDialog(dialogs, 'main'), /exactly one explanatory alert/);
  });
}

const requestUrl = 'https://example.test/carlos/CaseManagementEntryTicklerNoteSave';
const pageUrl = 'https://example.test/carlos/tickler/ViewTicklerMain?demoview=101';
const csrfGuardUrl = 'https://example.test/carlos/csrfguard';
const resource = url => ({type: 'error', text: 'Failed to load resource: the server responded with a status of 403 ()',
  location: {url}});
const application = {type: 'error', text: '[ticklerMain] Failed to save note (HTTP 403): ', location: {url: pageUrl}};

for (const variant of ['main', 'legacy']) {
  for (const origin of [requestUrl, csrfGuardUrl]) {
    test(`${variant} attributes its unique controlled 403 at ${new URL(origin).pathname}`, () => {
      const own = resource(origin);
      const unrelated = {type: 'error', text: 'Unrelated application failure', location: {url: pageUrl}};
      const entries = [own, ...(variant === 'main' ? [application] : []), unrelated];
      const acknowledged = ticklerFailureDiagnostics(entries, {variant, pageUrl, requestUrl, csrfGuardUrl});
      assert.deepEqual(acknowledged, [own, ...(variant === 'main' ? [application] : [])]);
      assert.deepEqual(entries.filter(entry => !acknowledged.includes(entry)), [unrelated]);
    });
  }
}

for (const [label, entries] of [
  ['missing resource', [application]],
  ['duplicate resources', [resource(requestUrl), resource(csrfGuardUrl), application]],
  ['foreign resource', [resource('https://example.test/carlos/other-resource'), application]],
  ['missing application callback', [resource(csrfGuardUrl)]],
]) {
  test(`the failure probe refuses ${label} diagnostics`, () => {
    assert.throws(() => ticklerFailureDiagnostics(entries,
      {variant: 'main', pageUrl, requestUrl, csrfGuardUrl}), /missing or ambiguous diagnostics/);
  });
}
