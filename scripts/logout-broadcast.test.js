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
    // The redirect after a sign-out runs at once. The time limit of a check never runs out here.
    setTimeout(callback, delay) { if (delay === 500) callback(); },
    clearTimeout() {},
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
    assert.ok(!signal.aborted);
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

function createSharedBrowserEnv() {
  const storage = new Map();
  const channels = new Map();
  const lockQueues = new Map();
  const timeouts = new Set();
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
      setTimeout(cb, delay) { const timer = {at: now + delay, cb}; timeouts.add(timer); return timer; },
      clearTimeout(timer) { timeouts.delete(timer); },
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
    advance(ms) {
      now += ms;
      for (const timer of timeouts) if (timer.at <= now && timeouts.delete(timer)) timer.cb();
    },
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
  assert.equal(follower.fetches.length, 0, 'follower should skip fetch after a recent heartbeat_ok');
});

for (const useLocks of [true, false]) {
  const mode = useLocks ? 'Web Locks' : 'storage lease';

  test(mode + ' tabs share one poll when three timers fire together, including at startup', async () => {
    const browser = createSharedBrowserEnv();
    const tabs = Array.from({length: 3}, () => browser.openTab({useLocks}));
    await Promise.resolve(); // Let the first Web Lock be granted.
    for (let tick = 1; tick <= 3; tick++) {
      browser.advance(60000);
      // Dispatch every timer before the leader can finish its fetch and announce success.
      await Promise.all(tabs.map(tab => tab.heartbeat()));
      assert.equal(tabs.reduce((sum, tab) => sum + tab.fetches.length, 0), tick);
    }
  });

  test(mode + ' followers check the server before timing out when the leader stalls', async () => {
    const browser = createSharedBrowserEnv();
    const leader = browser.openTab({useLocks, inactivityMinutes: '1'});
    const follower = browser.openTab({useLocks, inactivityMinutes: '1'});
    await Promise.resolve();
    browser.advance(60000);
    await leader.heartbeat();
    browser.advance(61000); // A fresh lease can outlast a short client timeout.
    await follower.heartbeat();
    assert.equal(follower.fetches.length, 1);
    assert.deepEqual(follower.calls, []);
  });
}

test('an expired storage lease allows the new leader to confirm the session before logout', async () => {
  const browser = createSharedBrowserEnv();
  const leader = browser.openTab({useLocks: false, inactivityMinutes: '2'});
  const follower = browser.openTab({useLocks: false, inactivityMinutes: '2'});
  browser.advance(60000);
  await leader.heartbeat();
  browser.advance(130000);
  await follower.heartbeat();
  assert.equal(follower.fetches.length, 1);
  assert.deepEqual(follower.calls, []);
});

test('a stalled request times out without overlapping polls or publishing a late success', async () => {
  const browser = createSharedBrowserEnv();
  let complete;
  const delayed = new Promise(resolve => { complete = resolve; });
  const tab = browser.openTab({useLocks: false, inactivityMinutes: '2', fetchImpl: () => delayed});
  browser.advance(60000);
  const pending = tab.heartbeat();
  browser.advance(61000);
  await tab.heartbeat();
  assert.equal(tab.fetches.length, 1);
  assert.deepEqual(tab.calls, ['Signed out', 'close']);
  complete({status: 200, ok: true, json: async () => ({valid: true})});
  await pending;
  assert.ok(!browser.storage.has('carlos_hb_ok:/carlos'));
});

/** A server that never answers. As in fetch, the request ends when its signal is aborted. */
const neverAnswered = (url, {signal}) => new Promise((resolve, reject) => {
  signal.addEventListener('abort', () => reject(signal.reason));
});

test('one check that is never answered does not sign out a session the server still holds', async () => {
  const browser = createSharedBrowserEnv();
  const signals = [];
  const tab = browser.openTab({inactivityMinutes: '2', fetchImpl: (url, options) => {
    signals.push(options.signal);
    return signals.length === 2 ? neverAnswered(url, options) : {ok: true, status: 200, json: async () => ({valid: true})};
  }});
  await Promise.resolve(); // Let the Web Lock be granted.
  browser.advance(60000);
  await tab.heartbeat();

  browser.advance(60000);
  const lost = tab.heartbeat();
  browser.advance(29999);
  assert.ok(!signals[1].aborted, 'a slow answer still has time to arrive');
  browser.advance(1);
  assert.ok(signals[1].aborted, 'the lost check is over before the next one is due');
  await lost;

  for (let minute = 0; minute < 3; minute++) {
    browser.advance(minute ? 60000 : 30000);
    await tab.heartbeat();
  }
  assert.equal(tab.fetches.length, 5, 'every later check is still made');
  assert.deepEqual(tab.calls, []);
});

test('a server that stops answering still signs the page out, one check at a time', async () => {
  const browser = createSharedBrowserEnv();
  let open = 0;
  const tab = browser.openTab({inactivityMinutes: '3', fetchImpl: async (url, options) => {
    if (tab.fetches.length === 1) return {ok: true, status: 200, json: async () => ({valid: true})};
    assert.equal(++open, 1, 'checks never overlap');
    try { return await neverAnswered(url, options); } finally { open--; }
  }});
  const start = browser.now();
  while (!tab.calls.length && browser.now() - start < 600000) {
    browser.advance(30000);
    if ((browser.now() - start) % 60000 === 0) tab.heartbeat();
    await new Promise(setImmediate);
  }
  assert.deepEqual(tab.calls, ['Signed out', 'close']);
  assert.equal(browser.now() - start, 270000, 'the last answer came at 1 minute, so the 3-minute limit is met at 4 and a half');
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
    setTimeout() {},
    clearTimeout() {},
    fetch: async url => { fetches.push(url); return {ok: true, status: 200, json: async () => ({valid: true})}; },
  };
  vm.runInNewContext(source, env);
  assert.equal(timers.length, 1);
  await timers[0]();
  assert.deepEqual(fetches, ['/carlos/status/SessionHeartbeat?autoRefresh=true']);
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
