// Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
'use strict';
const assert = require('node:assert/strict');
const {setTimeout: sleep} = require('node:timers/promises');

// A single test driver stands in for a shared admission point. Only a dispatched
// operation makes an HTTP request. Abort removes pending work, never frees a
// running slot early (the server could still be rendering the response).
function admission(limit, backlog = 14, timeoutMs = 60000) {
  assert.ok(limit === Infinity || (Number.isSafeInteger(limit) && limit > 0));
  assert.ok(Number.isSafeInteger(backlog) && backlog >= 0);
  const pending = new Set();
  let active = 0;

  return function submit(read, signal) {
    if (signal?.aborted) return Promise.reject(signal.reason);
    if (active >= limit && pending.size >= backlog) return Promise.reject(new Error('full'));
    return new Promise((resolve, reject) => {
      const deadline = performance.now() + timeoutMs;
      let timer;
      function remove() {
        pending.delete(start);
        clearTimeout(timer);
        signal?.removeEventListener('abort', cancel);
      }
      function cancel() {
        remove();
        reject(signal.reason);
      }
      function expire() {
        remove();
        reject(new Error('expired'));
      }
      async function start() {
        const late = pending.has(start) && performance.now() >= deadline;
        remove();
        if (late) {
          reject(new Error('expired'));
        } else {
          active++;
          try {
            resolve(await read());
          } catch (error) {
            reject(error);
          } finally {
            active--;
          }
        }
        pending.values().next().value?.();
      }
      if (active < limit) return void start();
      pending.add(start);
      signal?.addEventListener('abort', cancel, {once: true});
      timer = setTimeout(expire, timeoutMs);
    });
  };
}

// Each cell has the same 16 Load All, 72 first-page and 18 next-page requests.
// No timer waits for a previous response or stops when the last history finishes.
function arrivals(spacingMs) {
  const requests = [];
  for (let i = 0; i < 16; i++) requests.push({at: i * spacingMs, doctor: i, kind: 'all'});
  for (let i = 0; i < 72; i++) {
    requests.push({at: 250 + i * 100, doctor: 16 + i % 4, kind: 'first'});
    if (i % 4 === 0) requests.push({at: 300 + i * 100, doctor: 20, kind: 'next'});
  }
  return requests.sort((a, b) => a.at - b.at);
}

async function trial(read, spacingMs, limit) {
  const submit = admission(limit);
  const plan = arrivals(spacingMs);
  const epochMs = Date.now();
  const start = performance.now();
  const rows = await Promise.all(plan.map(async ({at, doctor, kind}) => {
    const due = start + at;
    await sleep(Math.max(0, Math.ceil(due - performance.now())));
    const queued = performance.now();
    let sent;
    async function dispatch() {
      sent = performance.now();
      return read(doctor, kind);
    }
    let outcome;
    try {
      outcome = await (kind === 'all' ? submit(dispatch) : dispatch());
    } catch (error) {
      outcome = ['full', 'expired'].includes(error.message) ? error.message : 'transport';
    }
    const end = performance.now();
    // Record scheduling delay separately, and include it in user-visible time.
    return {kind, outcome, lag: queued - due, wait: (sent ?? end) - queued,
      service: sent === undefined ? null : end - sent, total: end - due};
  }));
  return {epochMs, elapsedMs: performance.now() - start, spacingMs, limit: limit === Infinity ? 'off' : limit, rows};
}

module.exports = {admission, arrivals, trial};
