/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
'use strict';
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

function openResolve() {
  const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/admin/manageEmails.jsp'), 'utf8');
  const start = source.indexOf('        function resolve(emailLogId) {');
  const end = source.indexOf('        function resend(emailLogId)', start);
  assert.ok(start >= 0 && end > start, 'The production resolve function is unavailable');
  const state = {status: 'FAILED', removed: false, alerts: [], busy: false, confirmed: true, mutations: []};
  let request;
  const statusElement = {removeAttribute(name) { state.mutations.push(['#emailStatus7003', 'removeAttribute', name]); }};
  const $ = target => {
    const selector = target === statusElement ? '#emailStatus7003' : target;
    return {
      attr(name) { assert.equal(selector, '#emailSearchForm'); assert.equal(name, 'action'); return '/carlos/admin/ManageEmails'; },
      removeClass(value) {
        assert.equal(value, selector === '#emailStatus7003' ? 'status-tag-failed status-tag-pending' : 'vertical-status-divider-failed vertical-status-divider-pending');
        assert.ok(['#emailStatus7003', '#cardBody7003'].includes(selector));
        state.mutations.push([selector, 'removeClass', value]); return this;
      },
      addClass(value) {
        assert.equal(value, selector === '#emailStatus7003' ? 'status-tag-resolved' : 'vertical-status-divider-resolved');
        assert.ok(['#emailStatus7003', '#cardBody7003'].includes(selector));
        state.mutations.push([selector, 'addClass', value]); return this;
      },
      remove() { assert.equal(selector, '#btnResolve7003'); state.removed = true; },
      text(value) { assert.equal(selector, '#emailStatus7003'); state.status = value; },
    };
  };
  $.ajax = options => { request = options; };
  const context = vm.createContext({$, confirm: () => state.confirmed,
    document: {getElementById(id) { assert.equal(id, 'emailStatus7003'); return statusElement; }},
    bootstrap: {Popover: {getInstance(element) {
      assert.equal(element, statusElement);
      return {dispose() { state.mutations.push(['#emailStatus7003', 'disposePopover']); }};
    }}},
    ShowSpin: () => { state.busy = true; }, HideSpin: () => { state.busy = false; },
    alert: message => state.alerts.push(message), manageEmailsResolveConfirm: 'Confirm',
    manageEmailsResolved: 'RESOLVED', manageEmailsServerError: 'Resolution failed'});
  vm.runInContext(source.slice(start, end), context);
  return {state, click: () => vm.runInContext('resolve(7003)', context),
    request: () => request,
    receive(body, status = 200) {
      if (status !== 204 && request.dataType === 'json' && typeof body === 'string') {
        try { body = JSON.parse(body); }
        catch { request.error({}, 'parsererror', 'Invalid JSON'); return; }
      }
      request.success(body, status === 204 ? 'nocontent' : 'success', {status});
    },
  };
}

for (const [label, body] of [
  ['a followed sign-in page', '<html><form id="loginForm"></form></html>'],
  ['an empty response', ''],
  ['an unrelated JSON response', {}],
  ['an acknowledgement for another row', {resolvedLogId: '7004'}],
]) test(`Resolve preserves FAILED and its button after ${label}`, () => {
  const page = openResolve();
  page.click();
  page.receive(body);
  assert.equal(page.state.status, 'FAILED');
  assert.equal(page.state.removed, false);
  assert.deepEqual(page.state.mutations, []);
  assert.equal(page.state.busy, false);
  assert.deepEqual(page.state.alerts, ['Resolution failed']);
});

test('Resolve updates the requested card after a 204 acknowledgement', () => {
  const page = openResolve();
  page.click();
  assert.equal(page.request().method, 'POST');
  assert.equal(page.request().data, 'method=setResolved&logId=7003');
  page.receive(undefined, 204);
  assert.equal(page.state.status, 'RESOLVED');
  assert.equal(page.state.removed, true);
  assert.deepEqual(page.state.mutations, [
    ['#emailStatus7003', 'disposePopover'],
    ['#emailStatus7003', 'removeAttribute', 'data-bs-toggle'],
    ['#emailStatus7003', 'removeAttribute', 'data-bs-trigger'],
    ['#emailStatus7003', 'removeAttribute', 'data-bs-content'],
    ['#emailStatus7003', 'removeClass', 'status-tag-failed status-tag-pending'],
    ['#emailStatus7003', 'addClass', 'status-tag-resolved'],
    ['#cardBody7003', 'removeClass', 'vertical-status-divider-failed vertical-status-divider-pending'],
    ['#cardBody7003', 'addClass', 'vertical-status-divider-resolved'],
  ]);
  assert.equal(page.state.busy, false);
  assert.deepEqual(page.state.alerts, []);
});

test('Resolve keeps the unresolved card after a transport refusal', () => {
  const page = openResolve();
  page.click();
  page.request().error({status: 403}, 'error', 'Forbidden');
  assert.equal(page.state.status, 'FAILED');
  assert.equal(page.state.removed, false);
  assert.deepEqual(page.state.mutations, []);
  assert.equal(page.state.busy, false);
  assert.deepEqual(page.state.alerts, ['Resolution failed']);
});

test('cancelling Resolve sends no request and leaves the card intact', () => {
  const page = openResolve();
  page.state.confirmed = false;
  page.click();
  assert.equal(page.request(), undefined);
  assert.equal(page.state.status, 'FAILED');
  assert.equal(page.state.removed, false);
  assert.deepEqual(page.state.mutations, []);
  assert.equal(page.state.busy, false);
});
