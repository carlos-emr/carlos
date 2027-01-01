/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const jsp = fs.readFileSync('src/main/webapp/WEB-INF/jsp/lab/CA/ALL/labDisplay.jsp', 'utf8');
assert.match(jsp, /<carlos:script src="\/js\/lab\/labDisplay\.js"/);
const carlosPageJs = fs.readFileSync('src/main/webapp/js/carlosPage.js', 'utf8');
const labDisplayJs = fs.readFileSync('src/main/webapp/js/lab/labDisplay.js', 'utf8');
const conflictMessage = 'Reopen the report to review the assignment.';

function fixture() {
  const prompts = [], answers = [], alerts = [], requests = [];
  let reloads = 0, result = {ok: true, success: false};
  const settings = {
    contextPath: '/carlos',
    providerNo: '101',
    segmentId: '17',
    inWindow: false,
    matchOnLoad: false,
    unlinkUrl: '/carlos/lab/CA/ALL/UnlinkDemographic',
    labConfigs: [],
    messages: {
      unlink: 'Reason?',
      assignmentConflict: conflictMessage
    }
  };
  const root = {dataset: {settings: JSON.stringify(settings)}};
  const actions = new Map();
  const opener = {
    closed: false,
    location: {origin: 'https://example.test', reload() { reloads++; }}
  };
  const win = {
    opener,
    URL,
    URLSearchParams,
    FormData: class {},
    File: class {},
    Blob: class {},
    Element: class {},
    performance: {getEntriesByType: () => []},
    CarlosCsrf: {token: async () => 'synthetic token'},
    document: {
      readyState: 'loading',
      addEventListener() {},
      getElementById: id => id === 'lab-display-root' ? root : null
    },
    prompt(message, initial) { prompts.push(initial); return answers.shift(); },
    alert(message) { alerts.push(message); },
    console: {error() {}},
    location: {origin: 'https://example.test', reload() { reloads++; }},
    fetch(url, options) {
      requests.push(options);
      if (result instanceof Error) return Promise.reject(result);
      return Promise.resolve({
        ok: result.ok,
        status: result.status,
        redirected: false,
        url: `https://example.test${url}`,
        json: async () => ({success: result.success})
      });
    }
  };
  win.parent = win;
  win.window = win;
  vm.createContext(win);
  vm.runInContext(carlosPageJs, win);
  const realCarlosPage = win.carlosPage;
  win.carlosPage = {
    ...realCarlosPage,
    start() {},
    on(type, handlers) {
      for (const [name, fn] of Object.entries(handlers)) actions.set(`${type}:${name}`, fn);
    }
  };
  vm.runInContext(labDisplayJs, win);
  const flush = async () => {
    for (let i = 0; i < 6; i++) await new Promise(setImmediate);
  };
  const trigger = (id) => actions.get('click:lab.unlink')({
    dataset: {labNo: String(id), assignmentRevision: `revision-${id}`}
  });
  return {
    win, prompts, answers, alerts, requests, flush, trigger,
    result(value) { result = value; },
    reloads() { return reloads; },
    async unlink(id, answer) {
      answers.push(answer);
      trigger(id);
      await flush();
    }
  };
}

test('a stale unlink keeps its reason and shows the assignment conflict without reloading', async () => {
  const f = fixture();
  f.result({ok: false, status: 409});
  await f.unlink(17, 'incorrect chart');
  assert.deepEqual(f.alerts, [conflictMessage]);
  assert.equal(f.reloads(), 0);
  await f.unlink(17, null);
  assert.equal(f.prompts.at(-1), 'incorrect chart');
});

test('failed unlink reasons belong only to their own report', async () => {
  const f = fixture();
  await f.unlink(17, 'first reason');
  await f.unlink(23, 'second reason');
  await f.unlink(17, 'retry first');
  assert.deepEqual(f.prompts, ['Incorrect demographic', 'Incorrect demographic', 'first reason']);
  assert.deepEqual(f.requests.map(({body}) => new URLSearchParams(body).get('assignmentRevision')),
    ['revision-17', 'revision-23', 'revision-17']);
  assert.equal(f.reloads(), 0);
  assert.ok(f.alerts.every(message => message.includes('retained on this page') && message.includes('Refreshing will clear')));
});

test('a successful unlink clears only that report reason and refreshes both views', async () => {
  const f = fixture();
  await f.unlink(17, 'keep this reason');
  f.result({ok: true, success: true});
  await f.unlink(23, 'completed reason');
  assert.equal(f.reloads(), 2);
  assert.deepEqual(Object.fromEntries(new URLSearchParams(f.requests[1].body)),
    {reason: 'completed reason', labNo: '23', assignmentRevision: 'revision-23'});
  assert.equal(f.requests[1].headers['CSRF-TOKEN'], 'synthetic token');
  await f.unlink(17, null);
  await f.unlink(23, null);
  assert.deepEqual(f.prompts.slice(-2), ['keep this reason', 'Incorrect demographic']);
});

test('transport and HTTP failures retain the reason without reporting success', async () => {
  for (const failure of [new Error('synthetic transport failure'), {ok: false, status: 500, success: true}]) {
    const f = fixture(); f.result(failure);
    await f.unlink(17, 'retained reason');
    assert.equal(f.reloads(), 0);
    assert.equal(f.alerts.length, 1);
    await f.unlink(17, null);
    assert.equal(f.prompts.at(-1), 'retained reason');
  }
});

test('cancelled or empty reasons do not send an unlink request', async () => {
  const f = fixture();
  await f.unlink(17, null);
  await f.unlink(17, '');
  assert.equal(f.requests.length, 0);
  await f.unlink(17, null);
  assert.equal(f.prompts.at(-1), 'Incorrect demographic');
});

test('confirmed unlink refreshes the report when the opener is missing or closed', async () => {
  for (const opener of [null, {closed: true}]) {
    const f = fixture(); f.result({ok: true, success: true});
    f.win.opener = opener;
    await f.unlink(17, 'completed reason');
    assert.equal(f.reloads(), 1);
    assert.equal(f.alerts.length, 0);
    await f.unlink(17, null);
    assert.equal(f.prompts.at(-1), 'Incorrect demographic');
  }
});

for (const target of ['opener', 'report', 'both']) {
  test(`confirmed unlink remains successful when ${target} reload fails`, async () => {
    const f = fixture(); f.result({ok: true, success: true});
    const fail = () => { throw new Error('synthetic navigation failure'); };
    if (target === 'opener' || target === 'both') f.win.opener.location.reload = fail;
    if (target === 'report' || target === 'both') f.win.location.reload = fail;
    await f.unlink(17, 'completed reason');
    assert.equal(f.reloads(), target === 'both' ? 0 : 1);
    assert.equal(f.alerts.length, 1);
    assert.match(f.alerts[0], /^The lab was unlinked\./);
    assert.doesNotMatch(f.alerts[0], /could not be confirmed|reason is retained/);
    await f.unlink(17, null);
    assert.equal(f.prompts.at(-1), 'Incorrect demographic');
  });
}

for (const success of [false, true]) {
  test(`overlapping unlink requests are scoped by report and released after ${success ? 'success' : 'failure'}`, async () => {
    const f = fixture(), pending = new Map(), originalFetch = f.win.fetch;
    f.win.fetch = (url, options) => {
      f.requests.push(options);
      return new Promise(resolve => pending.set(new URLSearchParams(options.body).get('labNo'), resolve));
    };
    await f.unlink(17, 'first reason');
    f.trigger('17');
    await f.flush();
    assert.equal(f.requests.length, 1);
    assert.equal(f.prompts.length, 1);
    await f.unlink(23, 'other report');
    assert.equal(f.requests.length, 2);
    pending.get('17')({
      ok: true, status: 200, redirected: false, url: 'https://example.test/carlos/lab/CA/ALL/UnlinkDemographic',
      json: async () => ({success})
    });
    await f.flush();
    f.win.fetch = originalFetch;
    await f.unlink(17, 'retry reason');
    assert.equal(f.requests.length, 3);
    assert.equal(f.prompts.at(-1), success ? 'Incorrect demographic' : 'first reason');
    const promptsBefore23 = f.prompts.length;
    pending.get('23')({
      ok: true, status: 200, redirected: false, url: 'https://example.test/carlos/lab/CA/ALL/UnlinkDemographic',
      json: async () => ({success: false})
    });
    await f.flush();
    await f.unlink(23, null);
    assert.equal(f.prompts.length, promptsBefore23 + 1);
    assert.equal(f.prompts.at(-1), 'other report');
  });
}
