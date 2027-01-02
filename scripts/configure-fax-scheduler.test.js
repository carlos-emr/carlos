/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
'use strict';
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const SOURCE = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/configureFax.js'), 'utf8');

/** Runs the script of the page with a stand-in for jQuery that records what is sent and shown. */
function openPage() {
  const state = {requests: [], texts: {}, colours: {}, busy: false, timers: []};
  const handlers = {};
  const $ = selector => {
    if (typeof selector !== 'string') return {ready: run => run()};
    const element = {
      on(event, target, handler) { handlers[`${selector} ${event}`] = handler || target; return element; },
      click(handler) { handlers[`${selector} click`] = handler; return element; },
      text(value) { state.texts[selector] = value; return element; },
      css(name, value) { state.colours[selector] = value; return element; },
      attr: name => (selector === '#configFrm' && name === 'action' ? '/carlos/admin/ConfigureFax' : undefined),
      serialize: () => 'id=7&faxUser=123456',
      val: () => '7',
    };
    for (const name of ['prop', 'show', 'hide', 'toggle', 'removeClass', 'addClass', 'empty', 'append', 'is']) {
      element[name] = () => element;
    }
    return element;
  };
  $.ajax = options => { state.requests.push(options); };
  $.param = fields => fields.map(({name, value}) => `${name}=${value}`).join('&');
  const window = {addEventListener() {}, location: {href: 'http://localhost/carlos/admin/ViewConfigureFax'}};
  const config = {url: '/carlos/admin/ConfigureFax', testUrl: '/carlos/admin/TestFaxConnection',
    statusUrl: '/carlos/admin/FaxSchedulerStatus', restartUrl: '/carlos/admin/RestartFaxScheduler',
    pendingUrl: '/carlos/admin/PendingIncomingFaxes', restartFailed: 'Restart failed:', unknown: 'Unknown',
    never: 'Never', none: 'None', unableRetrieve: 'Unable'};
  vm.runInNewContext(SOURCE, {$, window, document: {currentScript: {dataset: config}}, console: {log() {}},
    setTimeout: run => state.timers.push(run), ShowSpin: () => { state.busy = true; }, HideSpin: () => { state.busy = false; }});
  state.requests.length = 0;
  return {state, window, press: id => handlers[`#${id} click`]({preventDefault() {}}), last: () => state.requests.at(-1)};
}

test('a restart that the server refused is shown as failed', () => {
  const page = openPage();
  page.press('restartFaxSchedulerBtn');
  page.last().success({success: false, message: 'FAKE the scheduler did not start'});
  assert.equal(page.state.texts['#faxStatusDetails'], 'Restart failed: FAKE the scheduler did not start');
  assert.equal(page.state.colours['#faxStatusDetails'], 'red');
  assert.equal(page.state.busy, false);
  assert.equal(page.state.timers.length, 0);
});

test('a restart that worked asks for the new state after a moment', () => {
  const page = openPage();
  page.press('restartFaxSchedulerBtn');
  assert.equal(page.last().url, '/carlos/admin/RestartFaxScheduler');
  assert.equal(page.last().method, 'POST');
  page.last().success({success: true});
  assert.equal(page.state.busy, true);
  page.state.timers[0]();
  assert.equal(page.last().url, '/carlos/admin/FaxSchedulerStatus');
  page.last().success({isRunning: true, faxSchedularStatus: 'Scheduler Running'});
  assert.equal(page.state.texts['#faxStatusDetails'], 'Scheduler Running');
  assert.equal(page.state.busy, false);
});

test('saving, testing and looking for received faxes each have an address of their own', () => {
  const page = openPage();
  page.press('submit');
  assert.equal(page.last().url, '/carlos/admin/ConfigureFax');
  assert.equal(page.last().method, 'POST');
  page.press('testSrfaxConnectionBtn');
  assert.equal(page.last().url, '/carlos/admin/TestFaxConnection');
  assert.equal(page.last().method, 'POST');
  page.window.getPendingIncomingFaxes();
  assert.equal(page.last().url, '/carlos/admin/PendingIncomingFaxes');
  assert.ok(page.state.requests.every(({url, data}) => !`${url} ${data || ''}`.includes('method=')));
});
