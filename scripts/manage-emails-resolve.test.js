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

function openResolve(status = 'FAILED') {
  const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/admin/manageEmails.jsp'), 'utf8');
  const start = source.indexOf('        function resolve(emailLogId) {');
  const end = source.indexOf('        function resend(emailLogId)', start);
  assert.ok(start >= 0 && end > start, 'The production resolve function is unavailable');
  const tag = status.toLowerCase();
  const state = {status, removed: false, noteRemoved: false, alerts: [], busy: false, confirmed: true, classes: {
    '#emailStatus7003': ['status-tag', `status-tag-${tag}`],
    '#cardBody7003': ['vertical-status-divider', `vertical-status-divider-${tag}`],
  }};
  let request;
  const $ = selector => ({
    attr(name) { assert.equal(selector, '#emailSearchForm'); assert.equal(name, 'action'); return '/carlos/admin/ManageEmails'; },
    removeClass(value) {
      const names = value.split(' ');
      state.classes[selector] = state.classes[selector].filter(name => !names.includes(name)); return this;
    },
    addClass(value) { state.classes[selector].push(value); return this; },
    remove() {
      assert.ok(['#btnResolve7003', '#deliveryNote7003'].includes(selector));
      if (selector === '#btnResolve7003') state.removed = true; else state.noteRemoved = true;
    },
    text(value) { assert.equal(selector, '#emailStatus7003'); state.status = value; },
  });
  $.ajax = options => { request = options; };
  const context = vm.createContext({$, confirm: () => state.confirmed,
    ShowSpin: () => { state.busy = true; }, HideSpin: () => { state.busy = false; },
    alert: message => state.alerts.push(message), manageEmailsResolveConfirm: 'Confirm',
    manageEmailsResolved: 'RESOLVED', manageEmailsServerError: 'Resolution failed'});
  vm.runInContext(source.slice(start, end), context);
  return {state, click: () => vm.runInContext('resolve(7003)', context),
    request: () => request,
    receive(body) {
      if (request.dataType === 'json' && typeof body === 'string') {
        try { body = JSON.parse(body); }
        catch { request.error({}, 'parsererror', 'Invalid JSON'); return; }
      }
      request.success(body);
    },
  };
}

const classesOf = tag => ({
  '#emailStatus7003': ['status-tag', `status-tag-${tag}`],
  '#cardBody7003': ['vertical-status-divider', `vertical-status-divider-${tag}`],
});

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
  assert.deepEqual(page.state.classes, classesOf('failed'));
  assert.equal(page.state.busy, false);
  assert.deepEqual(page.state.alerts, ['Resolution failed']);
});

test('Resolve updates the card only after the requested row is acknowledged', () => {
  const page = openResolve();
  page.click();
  assert.equal(page.request().method, 'POST');
  assert.equal(page.request().data, 'method=setResolved&logId=7003');
  page.receive({resolvedLogId: '7003'});
  assert.equal(page.state.status, 'RESOLVED');
  assert.equal(page.state.removed, true);
  assert.deepEqual(page.state.classes, classesOf('resolved'));
  assert.equal(page.state.busy, false);
  assert.deepEqual(page.state.alerts, []);
});

test('Resolve turns an unconfirmed card into a resolved one and removes the request to check', () => {
  const page = openResolve('UNCONFIRMED');
  page.click();
  page.receive({resolvedLogId: '7003'});
  assert.equal(page.state.status, 'RESOLVED');
  assert.equal(page.state.removed, true);
  assert.equal(page.state.noteRemoved, true);
  assert.deepEqual(page.state.classes, classesOf('resolved'));
});

test('Resolve keeps the unresolved card after a transport refusal', () => {
  const page = openResolve();
  page.click();
  page.request().error({status: 403}, 'error', 'Forbidden');
  assert.equal(page.state.status, 'FAILED');
  assert.equal(page.state.removed, false);
  assert.deepEqual(page.state.classes, classesOf('failed'));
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
  assert.deepEqual(page.state.classes, classesOf('failed'));
  assert.equal(page.state.busy, false);
});
