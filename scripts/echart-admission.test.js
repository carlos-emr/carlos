// Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
'use strict';
const {test} = require('node:test');
const assert = require('node:assert/strict');
const {admission, arrivals} = require('./exploratory/echart-admission/workload');
const {validate} = require('./exploratory/echart-admission/run');

test('only dispatched reads run, in FIFO order, including after failure and retry', async () => {
  const submit = admission(2, 2);
  const first = Promise.withResolvers();
  const second = Promise.withResolvers();
  const calls = [];
  const run = (name, value) => submit(() => {
    calls.push(name);
    return value;
  });
  const a = run('a', first.promise);
  const b = run('b', second.promise);
  const c = run('c', 3);
  const d = run('d', 4);
  await assert.rejects(run('e'), /full/);
  assert.deepEqual(calls, ['a', 'b']);
  first.reject(new Error('failed'));
  await assert.rejects(a, /failed/);
  assert.deepEqual(await Promise.all([c, d]), [3, 4]);
  assert.equal(await run('retry', 5), 5);
  second.resolve(2);
  assert.equal(await b, 2);
  assert.deepEqual(calls, ['a', 'b', 'c', 'd', 'retry']);
});

test('aborting pending work reclaims queue space while in-flight work retains its slot', async () => {
  const submit = admission(1, 1);
  const active = new AbortController();
  const queued = new AbortController();
  const read = Promise.withResolvers();
  const a = submit(() => read.promise, active.signal);
  const b = submit(() => assert.fail('stale read sent'), queued.signal);
  active.abort();
  queued.abort();
  await assert.rejects(b, {name: 'AbortError'});
  await assert.rejects(submit(() => 1, queued.signal), {name: 'AbortError'});
  let authorized = true;
  const c = submit(() => authorized);
  await assert.rejects(submit(() => 1), /full/);
  authorized = false;
  read.resolve();
  await a;
  assert.equal(await c, false);
});

test('a queue timeout never starts a request after a slot is released', async () => {
  const submit = admission(1, 1, 1);
  const hold = Promise.withResolvers();
  const running = submit(() => hold.promise);
  let calls = 0;
  await assert.rejects(submit(() => ++calls), /expired/);
  hold.resolve();
  await running;
  assert.equal(calls, 0);
});

test('fixed foreground arrivals do not depend on the full-history rate', () => {
  const burst = arrivals(25);
  const spread = arrivals(400);
  const pages = plan => plan.filter(request => request.kind !== 'all');
  assert.deepEqual(pages(burst), pages(spread));
  assert.equal(pages(burst).length, 90);
  for (const plan of [burst, spread]) {
    assert.equal(plan.length, 106);
    assert.equal(plan.filter(request => request.kind === 'first').length, 72);
    assert.equal(new Set(plan.map(request => request.doctor)).size, 21);
  }
});

test('a partial 200, stale marker, duplicate or out-of-order note fails the measurement', () => {
  const ids = ['3', '2', '1'];
  const body = '<input id="editWarn1"><input id="editWarn2">';
  const marker = '<div hidden data-note-batch data-size="2" data-offset="1"></div><!--carlos-note-batch-end-->';
  const check = html => validate(html, ids, 1, 1000000);
  assert.equal(check(body + marker), 'ok');
  assert.equal(check(body + '<input id="editWarn0">' + marker), 'ok');
  assert.equal(check(body), 'incomplete');
  assert.equal(check(body + marker.slice(0, -1)), 'incomplete');
  assert.equal(check(body + marker + marker), 'incomplete');
  assert.equal(check(body + '<div data-note-batch></div>' + marker), 'incomplete');
  assert.equal(check(body + marker.replace('offset="1"', 'offset="0"')), 'incomplete');
  assert.equal(check(body + marker.replace('offset="1"', 'offset="01"')), 'incomplete');
  assert.equal(check(body.replace('Warn1', 'Warn2') + marker), 'order');
  assert.equal(check('<input id="editWarn2"><input id="editWarn1">' + marker), 'order');
});

test('successful latency excludes rejected work, throughput includes drain, counters use trial deltas', () => {
  const {summarize} = require('./exploratory/echart-admission/summary');
  const rows = [
    {kind: 'all', outcome: 'ok', lag: 1, wait: 9, service: 90, total: 100},
    {kind: 'all', outcome: 'ok', lag: 2, wait: 10, service: 99, total: 111},
    {kind: 'all', outcome: 'full', lag: 3, wait: 0, service: null, total: 3},
  ];
  const samples = [
    [0, 0, 0, 0, 12, 1], [100, 1e9, 2, 21, 2, 0], [290, 1.3e9, 3, 33, 4, 0], [310, 2e9, 4, 50, 16, 1],
  ];
  assert.throws(() => summarize({epochMs: 100, elapsedMs: 200, rows}, samples.slice(0, -1)), /span/);
  const result = summarize({epochMs: 100, elapsedMs: 200, rows, reverse: true, block: 2}, samples);
  assert.equal(result.order, 'reverse');
  assert.equal(result.block, 2);
  assert.equal(result.errors, 1);
  assert.equal(result.requestsPerSec, 10);
  assert.equal(result.all_total50, 100);
  assert.equal(result.all_total95, 111);
  assert.equal(result.all_service95, 99);
  assert.equal(result.all_wait95, 10);
  assert.equal(result.meanActive, 3);
  assert.equal(result.peakActive, 4);
  assert.equal(result.cpuSec, 0.3);
  assert.equal(result.gcMs, 12);
});
