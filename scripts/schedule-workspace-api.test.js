/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * Schedule Workspace (#7452): how the page reads its settings and what each server answer means.
 * Every failure must reach the user as a notice, so each answer the server or the CSRF guard can
 * give is pinned to the kind the page reports.
 */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const api = require('../src/main/webapp/js/schedule-workspace/workspace-api');

const json = 'application/json;charset=UTF-8';

test('classify reports every refusal the workspace routes and the guards can give', () => {
  const cases = [
    [{status: 200, contentType: json, body: {}}, 'ok'],
    [{status: 204, contentType: json, body: null}, 'ok'],
    [{status: 204, contentType: '', write: true}, 'ok'],
    [{status: 401, contentType: json, body: {error: 'unauthorized'}}, 'session'],
    [{status: 200, redirected: true, url: 'https://clinic.example/carlos/logoutPage', contentType: 'text/html'}, 'session'],
    [{status: 200, redirected: true, url: 'https://clinic.example/carlos/index.jsp?x=1', contentType: 'text/html'}, 'session'],
    [{status: 200, redirected: true, url: 'https://clinic.example/carlos/index', contentType: 'text/html'}, 'session'],
    [{status: 200, redirected: true, url: 'https://clinic.example/carlos/index?errorMessage=x', contentType: 'text/html'}, 'session'],
    [{status: 200, redirected: true, url: 'https://clinic.example/carlos/login', contentType: 'text/html'}, 'session'],
    [{status: 200, contentType: 'text/html', write: true}, 'csrf'],
    [{status: 200, contentType: 'text/html', write: false}, 'failed'],
    [{status: 403, contentType: 'text/html', write: true}, 'csrf'],
    [{status: 403, contentType: 'text/html', write: true, denied: true}, 'forbidden'],
    [{status: 403, contentType: 'text/html', write: false}, 'forbidden'],
    [{status: 403, contentType: json, body: {error: 'forbidden'}, write: true}, 'forbidden'],
    [{status: 404, contentType: json, body: {error: 'notFound'}}, 'notFound'],
    [{status: 409, contentType: json, body: {error: 'stale'}}, 'stale'],
    [{status: 422, contentType: json, body: {error: 'invalidTransition'}}, 'invalid'],
    [{status: 400, contentType: json, body: {error: 'badRequest'}}, 'badRequest'],
    [{status: 428, contentType: json, body: {error: 'confirm', confirm: ['overlap']}}, 'confirm'],
    [{status: 428, contentType: json, body: {error: 'confirm', confirm: []}}, 'failed'],
    [{status: 500, contentType: 'text/html'}, 'failed'],
    [{status: 502, contentType: json, body: {error: 'x'}}, 'failed']
  ];
  for (const [answer, kind] of cases) {
    assert.equal(api.classify(answer).kind, kind, JSON.stringify(answer));
  }
});

test('classify keeps the reason and the confirmations a JSON refusal names', () => {
  const verdict = api.classify({status: 428, contentType: json,
    body: {error: 'confirm', confirm: ['confirmBooking', 7, 'overlap']}});
  assert.deepEqual(verdict, {kind: 'confirm', error: 'confirm', confirm: ['confirmBooking', 'overlap']});
  assert.equal(api.classify({status: 422, contentType: json, body: {error: 'crossesMidnight'}}).error, 'crossesMidnight');
  // An HTML page's body is never read as a reason.
  assert.equal(api.classify({status: 422, contentType: 'text/html', body: {error: 'x'}}).error, '');
});

test('a redirect elsewhere in the application is not taken for a signed-out session', () => {
  assert.equal(api.classify({status: 200, redirected: true, url: 'https://clinic.example/carlos/schedule/workspace/events',
    contentType: json, body: {}}).kind, 'ok');
  assert.equal(api.classify({status: 200, redirected: true, url: 'https://clinic.example/carlos/loginHelp',
    contentType: 'text/html'}).kind, 'failed');
});

test('appUrl builds a same-application address and drops absent parameters', () => {
  assert.equal(api.appUrl('/carlos', '/schedule/workspace/events', {mode: 'day', start: '2026-12-21', viewall: null, x: undefined}),
    '/carlos/schedule/workspace/events?mode=day&start=2026-12-21');
  assert.equal(api.appUrl('', '/schedule/workspace', {}), '/schedule/workspace');
  assert.equal(api.appUrl('/carlos', '/a', {q: 'a b&c'}), '/carlos/a?q=a+b%26c');
  for (const path of ['//evil.example/x', 'schedule', 'https://evil.example/', null]) {
    assert.throws(() => api.appUrl('/carlos', path, {}), /Not an application path/);
  }
});

test('isApplicationUrl accepts only paths inside this application', () => {
  assert.equal(api.isApplicationUrl('/carlos', '/carlos/appointment/appointmentcontrol?appointment_no=1'), true);
  for (const url of ['/other/x', '//evil.example/carlos/x', 'https://evil.example/carlos/x', 'javascript:alert(1)',
    '/carlos\\..\\x', '/carlos/x\nSet-Cookie', '', null, '/carlosx/y']) {
    assert.equal(api.isApplicationUrl('/carlos', url), false, String(url));
  }
  assert.equal(api.isApplicationUrl('', '/provider/x'), true);
});

test('label returns the server text, else the fallback, else the key', () => {
  const config = {labels: {today: 'Aujourd\u2019hui', empty: ''}};
  assert.equal(api.label(config, 'today', 'Today'), 'Aujourd\u2019hui');
  assert.equal(api.label(config, 'empty', 'Fallback'), 'Fallback');
  assert.equal(api.label(config, 'missing'), 'missing');
  assert.equal(api.label(config, 'toString', 'Safe'), 'Safe');
  assert.equal(api.label(null, 'x', 'y'), 'y');
});

test('readConfig reads the body settings and refuses missing or malformed ones', () => {
  const page = raw => ({body: {getAttribute: name => (name === 'data-sw-config' ? raw : null)}});
  const config = api.readConfig(page(JSON.stringify({contextPath: '/carlos', labels: {day: 'Day'}})));
  assert.equal(config.contextPath, '/carlos');
  assert.equal(config.labels.day, 'Day');
  assert.deepEqual(api.readConfig(page(JSON.stringify({contextPath: ''}))).labels, {});
  assert.throws(() => api.readConfig(page(null)), /missing/);
  assert.throws(() => api.readConfig(page('{"mode":"day"}')), /malformed/);
  assert.throws(() => api.readConfig(page('{')), SyntaxError);
});

function response(status, contentType, body, extra = {}) {
  return {
    status, redirected: !!extra.redirected, url: extra.url || 'https://clinic.example/carlos/schedule/workspace/events',
    headers: {get: name => (name.toLowerCase() === 'content-type' ? contentType : null)},
    json: async () => {
      if (body instanceof Error) throw body;
      return body;
    },
    text: async () => String(body || '')
  };
}

function withGlobals(globals, fn) {
  const saved = {};
  for (const name of Object.keys(globals)) {
    saved[name] = Object.getOwnPropertyDescriptor(globalThis, name);
    Object.defineProperty(globalThis, name, {value: globals[name], configurable: true, writable: true});
  }
  return Promise.resolve().then(fn).finally(() => {
    for (const name of Object.keys(globals)) {
      if (saved[name]) Object.defineProperty(globalThis, name, saved[name]);
      else delete globalThis[name];
    }
  });
}

test('getJson asks for JSON as an AJAX request and returns the body', async () => {
  let seen;
  await withGlobals({fetch: async (url, init) => {
    seen = {url, init};
    return response(200, json, {events: []});
  }}, async () => {
    assert.deepEqual(await api.getJson('/carlos/schedule/workspace/events?mode=day'), {events: []});
  });
  assert.equal(seen.init.method, 'GET');
  assert.equal(seen.init.credentials, 'same-origin');
  assert.equal(seen.init.headers['X-Requested-With'], 'XMLHttpRequest');
  assert.equal(seen.init.headers.Accept, 'application/json');
});

test('getJson turns a refusal, an unreadable body and a lost connection into workspace errors', async () => {
  const kinds = [];
  for (const answer of [() => response(401, json, {error: 'unauthorized'}),
    () => response(200, 'text/html', '<html>'), () => response(200, json, new SyntaxError('x')),
    () => {throw new TypeError('Failed to fetch');}]) {
    await withGlobals({fetch: async () => answer()}, async () => {
      await assert.rejects(api.getJson('/carlos/x'), error => {
        assert.ok(error instanceof api.WorkspaceError);
        kinds.push(error.kind);
        return true;
      });
    });
  }
  assert.deepEqual(kinds, ['session', 'failed', 'failed', 'network']);
});

test('getJson passes a cancellation through unchanged', async () => {
  const abort = Object.assign(new Error('aborted'), {name: 'AbortError'});
  await withGlobals({fetch: async () => {throw abort;}}, async () => {
    await assert.rejects(api.getJson('/carlos/x', new AbortController().signal), error => error === abort);
  });
});

test('a request that is never answered is lost after its limit, and a cancelled one is not', async (t) => {
  t.mock.timers.enable({apis: ['setTimeout']});
  const silent = (url, init) => new Promise((resolve, reject) => {
    const stop = () => reject(Object.assign(new Error('aborted'), {name: 'AbortError'}));
    if (init.signal.aborted) stop();
    init.signal.addEventListener('abort', stop);
  });
  await withGlobals({document: pageWithToken('T'), csrfTokenReady: null, fetch: silent}, async () => {
    const outcome = (promise) => promise.then(() => 'answered', (error) => error.kind || error.name);
    const read = outcome(api.getJson('/carlos/x'));
    const write = outcome(api.postForm('/carlos/x', {}));
    for (let i = 0; i < 5; i++) await new Promise((resolve) => setImmediate(resolve));
    t.mock.timers.tick(api.WRITE_LIMIT);
    assert.equal(await write, 'network', 'a move or a status change must not hold up every refresh');
    t.mock.timers.tick(api.READ_LIMIT);
    assert.equal(await read, 'network');

    const controller = new AbortController();
    const cancelled = outcome(api.getJson('/carlos/x', controller.signal));
    controller.abort();
    assert.equal(await cancelled, 'AbortError');
    assert.equal(await outcome(api.getJson('/carlos/x', controller.signal)), 'AbortError', 'nor is one cancelled before it began');
  });
});

test('unanswered tells a write that may be stored from one CARLOS refused', () => {
  const failure = (kind, status) => new api.WorkspaceError(kind, status);
  for (const lost of [failure('network', 0), failure('failed', 200), failure('failed', 500), failure('failed', 502),
    failure('failed', 504)]) {
    assert.equal(api.unanswered(lost), true, lost.kind + lost.status);
  }
  for (const known of [failure('failed', 503), failure('failed', 429), failure('stale', 409),
    failure('invalid', 422), failure('session', 401), failure('csrf', 403), null]) {
    assert.equal(api.unanswered(known), false, known && known.kind + known.status);
  }
});

function pageWithToken(token, readyState = 'complete') {
  return {
    readyState,
    addEventListener: (type, fn) => fn(),
    querySelectorAll: selector => (selector === 'input[name="CSRF-TOKEN"]' && token !== null ? [{value: token}] : [])
  };
}

test('postForm sends the fields and the CSRF token in a header', async () => {
  let seen;
  await withGlobals({document: pageWithToken('TOKEN-1'), csrfTokenReady: Promise.resolve('TOKEN-1'),
    fetch: async (url, init) => {
      seen = {url, init};
      return response(200, json, {appointmentNo: 5, editVersion: 2});
    }}, async () => {
    const answer = await api.postForm('/carlos/schedule/workspace/move', {appointmentNo: 5, acknowledged: null, start: '2026-12-21T09:15'});
    assert.deepEqual(answer, {appointmentNo: 5, editVersion: 2});
  });
  assert.equal(seen.init.method, 'POST');
  assert.equal(seen.init.headers['CSRF-TOKEN'], 'TOKEN-1');
  assert.equal(seen.init.headers['X-Requested-With'], 'XMLHttpRequest');
  assert.equal(seen.init.body, 'appointmentNo=5&start=2026-12-21T09%3A15');
});

test('postForm refuses to send without a token and reports it', async () => {
  let called = false;
  for (const token of ['', null]) {
    await withGlobals({document: pageWithToken(token), csrfTokenReady: Promise.reject(new Error('no token')),
      fetch: async () => {called = true;}}, async () => {
      await assert.rejects(api.postForm('/carlos/schedule/workspace/status', {}), error => error.kind === 'csrf');
    });
  }
  assert.equal(called, false);
});

test('postForm reports the CSRF guard answer to a write as a token failure', async () => {
  await withGlobals({document: pageWithToken('T'), csrfTokenReady: null,
    fetch: async () => response(403, 'text/html', '<html>Potential cross-site request forgery</html>')}, async () => {
    await assert.rejects(api.postForm('/carlos/schedule/workspace/status', {}), error => error.kind === 'csrf');
  });
  await withGlobals({document: pageWithToken('T'), csrfTokenReady: null,
    fetch: async () => response(428, json, {error: 'confirm', confirm: ['overlap']})}, async () => {
    await assert.rejects(api.postForm('/carlos/schedule/workspace/move', {}), error => {
      assert.equal(error.kind, 'confirm');
      assert.deepEqual(error.confirm, ['overlap']);
      assert.equal(error.status, 428);
      return true;
    });
  });
});

test('csrfToken takes the first token input that has a value', async () => {
  const page = {readyState: 'complete', addEventListener: (type, fn) => fn(),
    querySelectorAll: selector => (selector === 'input[name="CSRF-TOKEN"]'
      ? [{value: ''}, {value: 'FAKE-SECOND'}, {value: 'FAKE-THIRD'}] : [])};
  await withGlobals({csrfTokenReady: null}, async () => {
    assert.equal(await api.csrfToken(page), 'FAKE-SECOND');
  });
});

test('csrfToken waits for the page to finish loading before it reads the token', async () => {
  let ready;
  const page = {readyState: 'loading', addEventListener: (type, fn) => {ready = fn;},
    querySelectorAll: () => [{value: 'LATE'}]};
  await withGlobals({csrfTokenReady: null}, async () => {
    const pending = api.csrfToken(page);
    await Promise.resolve();
    assert.equal(typeof ready, 'function');
    ready();
    assert.equal(await pending, 'LATE');
  });
});

test('a token request that never answers is a token failure after the write limit, and nothing is sent', async (t) => {
  t.mock.timers.enable({apis: ['setTimeout']});
  const page = pageWithToken('');
  await withGlobals({document: page, csrfTokenReady: new Promise(() => {}),
    fetch: () => assert.fail('sent without a token')}, async () => {
    const write = api.postForm('/carlos/schedule/workspace/move', {}).then(() => 'answered', (error) => error.kind);
    for (let i = 0; i < 5; i++) await new Promise((resolve) => setImmediate(resolve));
    t.mock.timers.tick(api.WRITE_LIMIT);
    for (let i = 0; i < 5; i++) await new Promise((resolve) => setImmediate(resolve));
    assert.equal(await Promise.race([write, Promise.resolve('still waiting')]), 'csrf');
  });
});

test('postForm passes a cancellation through and sends nothing that was cancelled while it waited for the token', async () => {
  const controller = new AbortController();
  let release;
  const sent = [];
  await withGlobals({document: pageWithToken('T'), csrfTokenReady: new Promise((resolve) => { release = resolve; }),
    fetch: (url, init) => {
      if (init.signal.aborted) return Promise.reject(Object.assign(new Error('aborted'), {name: 'AbortError'}));
      sent.push(url);
      return new Promise(() => {});
    }}, async () => {
    const search = api.postForm('/carlos/demographic/SearchDemographic', {term: 'FAKE'}, controller.signal);
    controller.abort();
    release();
    await assert.rejects(search, (error) => error.name === 'AbortError');
    assert.deepEqual(sent, []);
  });
});

test('a search cancelled while its token is still coming ends at once, and leaves nothing listening', async (t) => {
  t.mock.timers.enable({apis: ['setTimeout']});
  const listening = new Set();
  const cancellable = () => {
    const controller = new AbortController();
    const {signal} = controller;
    const add = signal.addEventListener.bind(signal);
    const remove = signal.removeEventListener.bind(signal);
    signal.addEventListener = (type, listener, options) => { listening.add(listener); add(type, listener, options); };
    signal.removeEventListener = (type, listener) => { listening.delete(listener); remove(type, listener); };
    return controller;
  };
  const turns = async () => {
    for (let i = 0; i < 5; i++) await new Promise((resolve) => setImmediate(resolve));
  };
  await withGlobals({document: pageWithToken('T'), csrfTokenReady: new Promise(() => {}),
    fetch: () => assert.fail('sent after it was cancelled')}, async () => {
    const waiting = cancellable();
    const outcome = api.postForm('/carlos/demographic/SearchDemographic', {term: 'FAKE'}, waiting.signal)
      .then(() => 'answered', (error) => error.name);
    await turns();
    waiting.abort();
    await turns();
    assert.equal(await Promise.race([outcome, Promise.resolve('still waiting')]), 'AbortError');

    const before = cancellable();
    before.abort();
    await assert.rejects(api.postForm('/carlos/demographic/SearchDemographic', {}, before.signal),
      (error) => error.name === 'AbortError');
  });
  // No token at all is still a token failure, with a signal that nobody uses too.
  await withGlobals({document: pageWithToken(''), csrfTokenReady: Promise.reject(new Error('no token')),
    fetch: () => assert.fail('sent without a token')}, async () => {
    listening.clear();
    await assert.rejects(api.postForm('/carlos/demographic/SearchDemographic', {}, cancellable().signal),
      (error) => error.kind === 'csrf');
    assert.equal(listening.size, 0, 'the listener goes with the wait');
  });
});

test('CARLOS\'s permission page answers a write as forbidden, any other HTML refusal as the CSRF guard\'s', async () => {
  const page = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/error/securityError.jsp'), 'utf8');
  const answer = (html) => ({status: 403, redirected: false, url: 'https://clinic.example/carlos/schedule/workspace/move',
    headers: {get: () => 'text/html;charset=UTF-8'}, text: () => Promise.resolve(html)});
  await assert.rejects(api.readAnswer(answer(page), true), (failure) => failure.kind === 'forbidden');
  await assert.rejects(api.readAnswer(answer('<html>403</html>'), true), (failure) => failure.kind === 'csrf');
});

test('getJson preserves AbortError when cancelled while reading a JSON or text response body', async () => {
  const abort = Object.assign(new Error('aborted'), {name: 'AbortError'});
  const jsonAbort = {
    status: 200, redirected: false, url: 'https://clinic.example/carlos/schedule/workspace/events',
    headers: {get: () => json}, json: () => Promise.reject(abort)
  };
  const textAbort = {
    status: 403, redirected: false, url: 'https://clinic.example/carlos/schedule/workspace/events',
    headers: {get: () => 'text/html;charset=UTF-8'}, text: () => Promise.reject(abort)
  };
  for (const answer of [jsonAbort, textAbort]) {
    await withGlobals({fetch: async () => answer}, async () => {
      await assert.rejects(api.getJson('/carlos/x', new AbortController().signal), (error) => error === abort);
    });
  }
});

test('malformed JSON on non-2xx responses preserves status classification while 2xx still fails', async () => {
  for (const [status, expected] of [[401, 'session'], [409, 'stale'], [403, 'forbidden'], [200, 'failed']]) {
    await withGlobals({fetch: async () => response(status, json, new SyntaxError('truncated'))}, async () => {
      await assert.rejects(api.getJson('/carlos/x'), (failure) =>
        failure instanceof api.WorkspaceError && failure.kind === expected && failure.status === status);
    });
  }
});
