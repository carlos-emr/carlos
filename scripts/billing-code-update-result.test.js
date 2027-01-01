/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');
const jsp = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingCodeUpdate.jsp'), 'utf8');
const script = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/js/billing/CA/ON/billingCodeUpdate.js'), 'utf8');

test('description update returns to the search without accessing or refreshing the unsaved bill', () => {
  assert.match(jsp, /<carlos:script\s+src="\/js\/billing\/CA\/ON\/billingCodeUpdate\.js"/);
  assert.match(jsp, /data-start="billing\.codeUpdate"/);
  const navigations = [];
  const starts = new Map();
  const self = {};
  Object.defineProperty(self, 'opener', { get() { throw new Error('The unsaved correction must stay untouched'); } });
  const carlosPage = { start: (name, fn) => starts.set(name, fn) };
  vm.runInNewContext(script, { carlosPage, history: { go: direction => navigations.push(direction) }, self });
  assert.equal(typeof starts.get('billing.codeUpdate'), 'function');
  starts.get('billing.codeUpdate')();
  assert.deepEqual(navigations, [-1]);
});
