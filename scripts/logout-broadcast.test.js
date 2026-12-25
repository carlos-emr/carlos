/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const test = require('node:test');

const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/share/javascript/logoutBroadcast.js'), 'utf8');

function page() {
  const listeners = {};
  const signals = [];
  const calls = [];
  const timers = [];
  const window = {addEventListener(name, callback) { listeners[name] = callback; },
    close() { calls.push('close'); }, location: {}};
  const context = vm.createContext({
    window, AbortController,
    document: {currentScript: {dataset: {contextPath: '/clinic', inactivityMinutes: '60', logoutMessage: 'Signed out'}},
      createElement: () => ({style: {}}), body: {appendChild: element => calls.push(element.textContent)}},
    localStorage: {setItem: key => signals.push(key), removeItem() {}},
    setInterval(callback, delay) { assert.equal(delay, 60000); timers.push(callback); },
    setTimeout(callback) { callback(); },
    fetch: async () => ({ok: true, json: async () => ({valid: false})})
  });
  vm.runInContext(source, context);
  vm.runInContext(source, context);
  assert.equal(timers.length, 1);
  return {context, listeners, signals, calls, heartbeat: timers[0]};
}

for (const stage of ['request', 'json']) {
  test('a retired ' + stage + ' response cannot sign out a restored page', async () => {
    const p = page();
    let complete, signal;
    const delayed = new Promise(resolve => { complete = resolve; });
    const next = p.context.fetch;
    p.context.fetch = (url, options) => {
      assert.equal(url, '/clinic/status/SessionHeartbeat?autoRefresh=true');
      signal = options.signal;
      return stage === 'request' ? delayed : {ok: true, json: () => delayed};
    };
    const pending = p.heartbeat();
    await Promise.resolve();
    p.listeners.pagehide();
    assert.ok(signal.aborted);
    p.listeners.pageshow();
    complete(stage === 'request' ? {status: 401} : {valid: false});
    await pending;
    assert.deepEqual(p.calls, []);
    p.context.fetch = next;
    await p.heartbeat();
    assert.deepEqual(p.calls, ['Signed out', 'close']);
    assert.deepEqual(p.signals, ['carlos_logout_signal']);
    assert.equal(p.context.window.location.href, '/clinic/index');
  });
}

test('a heartbeat that fails for a while leaves the page open', async () => {
  const p = page();
  for (const answer of [{status: 503, ok: false}, {status: 200, ok: true, json: async () => ({valid: true})}]) {
    p.context.fetch = async () => answer;
    await p.heartbeat();
  }
  assert.deepEqual(p.calls, []);
});

test('a storage logout is handled once without rebroadcasting', () => {
  const p = page();
  p.listeners.storage({key: 'other'});
  assert.deepEqual(p.calls, []);
  p.listeners.storage({key: 'carlos_logout_signal'});
  p.listeners.storage({key: 'carlos_logout_signal'});
  assert.deepEqual(p.signals, []);
  assert.deepEqual(p.calls, ['Signed out', 'close']);
});

/** What fetch gives once it has followed a redirect: the page it ended on, and no JSON. */
const redirectedTo = (address) => async () => ({ok: true, status: 200, redirected: true, url: 'https://clinic.invalid' + address,
  json: async () => { throw new SyntaxError('Unexpected token <'); }});

for (const [what, answer] of [
  ['answered as idle', async () => ({ok: true, status: 200, json: async () => ({valid: false, idle: true})})],
  ['sent on to the sign-out page', redirectedTo('/clinic/logoutPage')],
  ['sent on to it with a message', redirectedTo('/clinic/logoutPage?autoLogout=true&errorMessage=logged%20out')]]) {
  test('a heartbeat ' + what + ' covers the page and ends the session there', async () => {
    const p = page();
    p.context.fetch = answer;
    await p.heartbeat();
    assert.deepEqual(p.calls, ['Signed out'], 'nothing is readable any more, and the window stays to end the session');
    assert.equal(p.context.window.location.href, '/clinic/logoutPage');
    assert.deepEqual(p.signals, [], 'that page tells the other windows, once it can end the session they would sign in over');

    p.listeners.storage({key: 'carlos_logout_signal'});
    p.context.window.location.href = 'kept';
    await p.heartbeat();
    assert.deepEqual([p.calls, p.context.window.location.href], [['Signed out'], 'kept'], 'it is left once');
  });
}

test('a heartbeat sent on to another page says nothing about the session', async () => {
  const p = page();
  const warnings = [];
  p.context.console = {warn: (...said) => warnings.push(said)};
  p.context.fetch = redirectedTo('/clinic/maintenance');
  await p.heartbeat();
  assert.deepEqual([p.calls, p.context.window.location.href, warnings.length], [[], undefined, 1]);
});
