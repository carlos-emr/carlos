/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * The master record page leaves the patient search out for a user without the right to search
 * patients. Its scripts still have to run to their end: a script that stopped at the missing
 * search would leave out the checks and buttons that come after it.
 *
 * Run with:
 *   node --test scripts/master-record-without-search.test.js
 */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const SCRIPTS = path.join(__dirname, '../src/main/webapp/js/demographic');
const run = (name, context) => vm.runInNewContext(fs.readFileSync(path.join(SCRIPTS, name), 'utf8'), context);

/** Opens the page as far as record-navigation.js and the load listener of record-actions.js go. */
function load(titlesearch) {
  const calls = [];
  const body = {};
  const context = {
    focus() { calls.push('window'); },
    checkONReferralNo() { calls.push('referral number'); },
    checkRosterStatus2() { calls.push('roster status'); },
    document: {
      body, titlesearch, currentScript: { dataset: {} },
      querySelectorAll: (selector) => selector === '[data-record-load="record"]' ? [body] : [],
      getElementById: () => null,
    },
    addEventListener(event, listener) { if (event === 'load') { listener(); } },
  };
  context.window = context;
  vm.createContext(context);
  for (const name of ['record-navigation.js', 'record-actions.js']) {
    vm.runInContext(fs.readFileSync(path.join(SCRIPTS, name), 'utf8'), context);
  }
  return calls;
}

test('the checks on opening a record run without a search form', () => {
  assert.deepEqual(load(undefined), ['window', 'referral number', 'roster status']);
});

test('opening a record puts the cursor in the search field when there is one', () => {
  const calls = [];
  const keyword = { focus() { calls.push('focus'); }, select() { calls.push('select'); } };
  assert.deepEqual(load({ keyword }), ['window', 'referral number', 'roster status']);
  assert.deepEqual(calls, ['focus', 'select']);
});

test('the other buttons of the page work without the search button', () => {
  const bound = [];
  const element = (id) => ({
    dataset: { showText: 'Show', hideText: 'Hide' }, classList: { toggle: () => true },
    addEventListener() { bound.push(id); }, setAttribute() {}, getAttribute: () => 'false',
    querySelector: () => element(id + ' button'), querySelectorAll: () => [],
  });
  run('master-record.js', {
    document: {
      getElementById: (id) => ['masterRecordSearch', 'searchTable'].includes(id) ? null : element(id),
      querySelectorAll: () => [], addEventListener() { bound.push('document'); },
    },
  });
  assert.ok(bound.includes('editBtn') && bound.includes('toggleEmptyFields'), bound.join(', '));
});
