/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

function browserCode(file, start, stop) {
  const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp', file), 'utf8');
  const from = source.indexOf(start);
  const to = source.indexOf(stop, from);
  assert.ok(from >= 0 && to > from, 'Missing script block starting with ' + start);
  return source.slice(from, to);
}

test('blocked and closed chart windows leave no timer, and only a mapped window reloads a panel', () => {
  const calls = [];
  let tick;
  const chart = {
    ctx: '/carlos', openWindows: {}, reloadWindows: { blocked: '/stale', blockeddiv: 'old' }, updateDivTimer: null, self: {},
    window: { open: () => null },
    setInterval(callback) { assert.equal(tick, undefined); tick = callback; return 42; },
    clearInterval(id) { assert.equal(id, 42); tick = undefined; },
    loadDiv(...args) { calls.push(args); },
  };
  vm.runInNewContext(browserCode('js/newCaseManagementView.js', 'function popupPage(', 'function urlencode('), chart);
  chart.popupPage(600, 700, 'blocked', '/blocked');
  assert.equal(tick, undefined);
  assert.deepEqual(chart.openWindows, {});
  assert.deepEqual(chart.reloadWindows, {});

  chart.window.open = () => ({ closed: false, focus() {} });
  chart.popupPage(600, 700, 'blocked', '/retry');
  chart.popupPage(600, 700, 'group', '/group');
  chart.popupPage(600, 700, 'mapped', '/form');
  chart.reloadWindows.mapped = '/panel';
  chart.reloadWindows.mappeddiv = 'forms';
  chart.openWindows.legacy = null;
  chart.openWindows.blocked.closed = true;
  chart.openWindows.group.closed = true;
  tick();
  assert.deepEqual(Object.keys(chart.openWindows), ['mapped']);
  assert.deepEqual(calls, []);

  chart.openWindows.mapped.closed = true;
  tick();
  assert.deepEqual(calls, [['forms', '/panel', 0]]);
  assert.deepEqual(chart.openWindows, {});
  assert.deepEqual(chart.reloadWindows, {});
  assert.equal(tick, undefined);
  assert.equal(chart.updateDivTimer, null);
});

test('a selected vaccine brand survives manual lot entry and the placeholder preserves the entered name', () => {
  const fields = {
    cvcName: { selectedIndex: 0, options: [{ value: '15', text: 'FAKE brand' }, { value: '-1', text: 'Other' }] },
    cvcLot: { style: { display: 'none' }, value: 'catalogue' },
    lot: { value: 'manual' }, name: { value: '' },
  };
  const form = { document: { getElementById: id => fields[id] } };
  vm.runInNewContext(browserCode('WEB-INF/jsp/prevention/AddPreventionData.jsp',
    'function copyLot()', 'function cancelCloseWarning()'), form);
  form.copyLot();
  assert.equal(fields.name.value, 'FAKE brand');
  assert.equal(fields.lot.value, 'manual');
  fields.cvcLot.style.display = '';
  form.copyLot();
  assert.equal(fields.lot.value, 'catalogue');
  fields.cvcName.selectedIndex = 1;
  fields.name.value = 'entered';
  form.copyLot();
  assert.equal(fields.name.value, 'entered');
});
