/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const vm = require('node:vm');
const {failureMark, consumeExpectedFailure, consumeAbortedFetch, gateLockReports} = require('./lib/concurrency-support');
test('expected concurrency refusal consumes only its scoped response and keeps earlier failures', () => {
  const old = {status: 500, method: 'GET', url: 'https://example.test/old'};
  const recorder = {badResponses: [old], consoleIssues: [], requestFailures: []};
  const mark = failureMark(recorder);
  recorder.badResponses.push({status: 409, method: 'POST', url: 'https://example.test/save?id=1'});
  consumeExpectedFailure(recorder, mark, {status: 409, path: /^\/save$/});
  assert.deepEqual(recorder.badResponses, [old]);
  recorder.badResponses.push({status: 500, method: 'POST', url: 'https://example.test/save'});
  assert.throws(() => consumeExpectedFailure(recorder, mark, {status: 409, path: /^\/save$/}), /Expected/);
  assert.equal(recorder.badResponses.length, 2);
});
test('aborted fetch cleanup preserves unrelated network failures', () => {
  const recorder = {badResponses: [], consoleIssues: [], requestFailures: []};
  const mark = failureMark(recorder);
  const unrelated = {resourceType: 'fetch', errorText: 'ERR_CONNECTION_RESET', url: 'https://example.test/save'};
  recorder.requestFailures.push(unrelated, {resourceType: 'fetch', errorText: 'ERR_ABORTED', url: 'https://example.test/save'});
  consumeAbortedFetch(recorder, mark, /^\/save$/);
  assert.deepEqual(recorder.requestFailures, [unrelated]);
});

/** A chart window with a CarlosAjax that records each request, run through the gate's own source. */
function chartWindow() {
  const sent = [];
  const page = {
    URL,
    location: {href: 'https://127.0.0.1/carlos/CaseManagementEntrySetUpMainEncounter'},
    CarlosAjax: {
      request(url, options) {
        const listeners = {};
        const request = {url, options, addEventListener: (type, listener) => { listeners[type] = listener; },
          end: () => listeners.loadend()};
        sent.push(request);
        return request;
      },
    },
  };
  page.window = page;
  vm.createContext(page);
  // Playwright sends the function's source to the page, so it must run with nothing but the page.
  const installed = vm.runInContext(`(${gateLockReports.toString()})()`, page);
  return {page, sent, installed, post: (route, body) => vm.runInContext(
    `CarlosAjax.request('/carlos/${route}?autoRefresh=true', {method: 'post', postBody: ${JSON.stringify(body)}})`, page)};
}

test('lock report gate counts each renewal until its request ends, and passes other posts untouched', () => {
  const chart = chartWindow();
  assert.equal(chart.installed, true);
  const gate = chart.page.__carlosLockReports;
  chart.post('CaseManagementEntryRenewNoteLock', 'demographicNo=1&noteId=0');
  chart.post('CaseManagementEntrySaveDraft', 'demographicNo=1');
  assert.equal(chart.sent.length, 2);
  assert.equal(gate.inFlight, 1);
  chart.sent[0].end();
  assert.equal(gate.inFlight, 0);
  // Installing twice keeps one gate, so a renewal is never counted twice.
  assert.equal(vm.runInContext(`(${gateLockReports.toString()})()`, chart.page), true);
  chart.post('CaseManagementEntryRenewNoteLock', 'demographicNo=1&noteId=0');
  assert.equal(gate.inFlight, 1);
});

test('stopped lock report gate withholds a renewal a pending heartbeat continuation tries, until resumed', () => {
  const chart = chartWindow();
  const gate = chart.page.__carlosLockReports;
  gate.stopped = true;
  assert.equal(chart.post('CaseManagementEntryRenewNoteLock', 'demographicNo=1&noteId=7'), undefined);
  assert.equal(chart.sent.length, 0);
  assert.equal(gate.withheld, 1);
  assert.equal(gate.inFlight, 0);
  // Other chart posts still go out while the reports are stopped.
  chart.post('CaseManagementEntrySaveDraft', 'demographicNo=1');
  assert.equal(chart.sent.length, 1);
  gate.stopped = false;
  chart.post('CaseManagementEntryRenewNoteLock', 'demographicNo=1&noteId=7');
  assert.equal(chart.sent.length, 2);
  assert.equal(gate.inFlight, 1);
});

test('lock report gate reports a window without CarlosAjax instead of watching nothing', () => {
  const page = {URL};
  page.window = page;
  vm.createContext(page);
  assert.equal(vm.runInContext(`(${gateLockReports.toString()})()`, page), false);
  assert.equal(page.__carlosLockReports, undefined);
});
