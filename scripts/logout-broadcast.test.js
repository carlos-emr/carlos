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

test('a storage logout is handled once without rebroadcasting', () => {
  const p = page();
  p.listeners.storage({key: 'other'});
  assert.deepEqual(p.calls, []);
  p.listeners.storage({key: 'carlos_logout_signal'});
  p.listeners.storage({key: 'carlos_logout_signal'});
  assert.deepEqual(p.signals, []);
  assert.deepEqual(p.calls, ['Signed out', 'close']);
});

function createSharedBrowserEnv() {
  const storage = new Map();
  const channels = new Map();
  const lockQueues = new Map();
  let now = 1_000_000;

  class MockBroadcastChannel {
    constructor(name) {
      this.name = name;
      this.closed = false;
      if (!channels.has(name)) channels.set(name, new Set());
      channels.get(name).add(this);
    }
    postMessage(data) {
      if (this.closed) return;
      for (const peer of channels.get(this.name) || []) {
        if (peer !== this && !peer.closed && typeof peer.onmessage === 'function') {
          peer.onmessage({data});
        }
      }
    }
    close() {
      this.closed = true;
      channels.get(this.name)?.delete(this);
    }
  }

  function requestLock(name, callback) {
    return new Promise((resolve, reject) => {
      if (!lockQueues.has(name)) lockQueues.set(name, {held: false, queue: []});
      const slot = lockQueues.get(name);
      const run = () => {
        slot.held = true;
        Promise.resolve().then(callback).then(
          val => { slot.held = false; resolve(val); const next = slot.queue.shift(); if (next) next(); },
          err => { slot.held = false; reject(err); const next = slot.queue.shift(); if (next) next(); }
        );
      };
      if (!slot.held) run();
      else slot.queue.push(run);
    });
  }

  function openTab({contextPath = '/carlos', inactivityMinutes = '60', useLocks = true, fetchImpl} = {}) {
    const listeners = {};
    const calls = [];
    const fetches = [];
    const timers = [];
    const localStorage = {
      getItem: key => storage.has(key) ? storage.get(key) : null,
      setItem: (key, val) => { storage.set(key, String(val)); },
      removeItem: key => { storage.delete(key); },
    };
    const window = {
      addEventListener(name, cb) { listeners[name] = cb; },
      close() { calls.push('close'); },
      location: {},
    };
    const DateProxy = class extends Date {
      constructor(...args) { super(...(args.length ? args : [now])); }
      static now() { return now; }
    };
    const env = {
      window, AbortController, Date: DateProxy, localStorage,
      BroadcastChannel: MockBroadcastChannel,
      console: {warn() {}},
      document: {
        currentScript: {dataset: {contextPath, inactivityMinutes: String(inactivityMinutes), logoutMessage: 'Signed out'}},
        createElement: () => ({style: {}}),
        body: {appendChild: el => calls.push(el.textContent)},
      },
      setInterval(cb, delay) { assert.equal(delay, 60000); timers.push(cb); },
      setTimeout(cb) { cb(); },
      fetch: async (url, opts) => {
        fetches.push(url);
        return fetchImpl ? fetchImpl(url, opts) : {ok: true, status: 200, json: async () => ({valid: true})};
      },
    };
    if (useLocks) {
      env.navigator = {locks: {request: requestLock}};
    }
    vm.runInNewContext(source, env);
    return {env, listeners, calls, fetches, heartbeat: timers[0]};
  }

  return {
    storage,
    advance(ms) { now += ms; },
    now: () => now,
    openTab,
  };
}

test('leader polls once and followers skip network fetches while peer heartbeat_ok is fresh', async () => {
  const browser = createSharedBrowserEnv();
  const leader = browser.openTab({contextPath: '/carlos'});
  const follower = browser.openTab({contextPath: '/carlos'});
  await Promise.resolve();
  await Promise.resolve();

  browser.advance(60000);
  await leader.heartbeat();
  assert.equal(leader.fetches.length, 1);

  browser.advance(10000);
  await follower.heartbeat();
  assert.equal(follower.fetches.length, 0, 'follower should skip fetch when genuine heartbeat_ok is < 55s old');
});

test('followers never extend session on a leader lease tick alone and fail over before timeout when leader freezes', async () => {
  const browser = createSharedBrowserEnv();
  const leader = browser.openTab({contextPath: '/carlos', inactivityMinutes: '2', useLocks: false});
  const follower = browser.openTab({contextPath: '/carlos', inactivityMinutes: '2', useLocks: false});

  // Leader acquires storage lease only (simulate leader holding lease without completing a 200 OK).
  browser.storage.set('carlos_hb_leader:/carlos', JSON.stringify({id: 'frozen-leader', exp: browser.now() + 999999}));

  // Advance beyond the 2-minute client inactivity timeout without any genuine heartbeat_ok.
  browser.advance(130000);
  // Follower MUST execute a direct SessionHeartbeat fetch BEFORE evaluating now - lastOk > timeout.
  await follower.heartbeat();
  assert.equal(follower.fetches.length, 1, 'follower must fail over to direct fetch when leader is stale');
  assert.deepEqual(follower.calls, [], 'valid server heartbeat must keep active session signed in');
  assert.equal(leader.fetches.length, 0);
});

test('different context paths isolate heartbeat coordination keys and logout clears lease and peerOk', async () => {
  const browser = createSharedBrowserEnv();
  const clinicA = browser.openTab({contextPath: '/clinicA', useLocks: false});
  const clinicB = browser.openTab({contextPath: '/clinicB', useLocks: false});

  browser.advance(60000);
  await clinicA.heartbeat();
  assert.equal(clinicA.fetches.length, 1);
  assert.ok(browser.storage.has('carlos_hb_ok:/clinicA'));
  assert.ok(!browser.storage.has('carlos_hb_ok:/clinicB'));

  // Clinic B cannot reuse Clinic A's heartbeat_ok and must still poll its own backend.
  browser.advance(5000);
  await clinicB.heartbeat();
  assert.equal(clinicB.fetches.length, 1);

  // Logout in Clinic A clears Clinic A's coordination keys without touching Clinic B's.
  clinicA.env.fetch = async () => ({ok: true, status: 200, json: async () => ({valid: false})});
  browser.advance(60000);
  await clinicA.heartbeat();
  assert.ok(!browser.storage.has('carlos_hb_leader:/clinicA'));
  assert.ok(!browser.storage.has('carlos_hb_ok:/clinicA'));
  assert.ok(browser.storage.has('carlos_hb_ok:/clinicB'));
});

test('sandboxed SecurityError on BroadcastChannel, navigator.locks, and localStorage falls back to standalone polling', async () => {
  const timers = [];
  const fetches = [];
  const securityError = () => { throw new Error('SecurityError'); };
  const window = {addEventListener() {}, close() {}, location: {}};
  const env = {
    window, AbortController,
    console: {warn() {}},
    BroadcastChannel: function () { securityError(); },
    navigator: {locks: {request: securityError}},
    get localStorage() { securityError(); },
    document: {
      currentScript: {dataset: {contextPath: '/carlos', inactivityMinutes: '60', logoutMessage: 'Signed out'}},
      createElement: () => ({style: {}}),
      body: {appendChild() {}},
    },
    setInterval(cb) { timers.push(cb); },
    setTimeout(cb) { cb(); },
    fetch: async url => { fetches.push(url); return {ok: true, status: 200, json: async () => ({valid: true})}; },
  };
  vm.runInNewContext(source, env);
  assert.equal(timers.length, 1);
  await timers[0]();
  assert.deepEqual(fetches, ['/carlos/status/SessionHeartbeat?autoRefresh=true']);
});
