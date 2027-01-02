/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/dxJSONCodeSearch.js'), 'utf8');

/** Loads the script into a page with this code system chosen, types a word and returns what was sent and shown. */
function search(codeSystem, answer) {
  const requests = [];
  const shown = [];
  const fields = new Map();
  function jQuery(selector) {
    return {
      ready: callback => callback(),
      on() {},
      val: () => codeSystem,
      autocomplete: options => fields.set(selector, options),
    };
  }
  jQuery.ajax = request => {
    requests.push(request);
    request.success(answer);
  };
  jQuery.map = (items, change) => items.map(change);
  const context = { jQuery, document: {}, ctx: '/clinic' };
  vm.createContext(context);
  vm.runInContext(source, context);
  fields.get('#jsonDxSearch, .jsonDxSearch').source({ term: 'fake word' }, items => shown.push(...items));
  return { requests, shown };
}

test('shouldAskTheSearchOfTheChosenSystem_forEverySystemThatHasOne', () => {
  for (const [codeSystem, address] of [['icd9', '/clinic/dxCodeSearchICD9JSON'],
    ['icd10', '/clinic/dxCodeSearchICD10JSON'], ['msp', '/clinic/dxCodeSearchMSPJSON']]) {
    const { requests, shown } = search(codeSystem, [{ id: 7, code: '401', description: ' FAKE HYPERTENSION ' }]);

    assert.deepEqual(requests.map(request => [request.type, request.url, { ...request.data }]),
      [['POST', address, { keyword: 'fake word' }]]);
    assert.deepEqual(shown.map(item => ({ ...item })), [{ label: '401: FAKE HYPERTENSION', value: '401', id: 7 }]);
  }
});

test('shouldSayThatNothingWasFound_whenTheSystemHasNoSearchOrTheListIsEmpty', () => {
  const nothing = [{ label: 'No results', value: '0', id: '0' }];
  for (const codeSystem of ['ichppccode', '']) {
    const { requests, shown } = search(codeSystem);

    assert.deepEqual(requests, []);
    assert.deepEqual(shown.map(item => ({ ...item })), nothing);
  }
  assert.deepEqual(search('icd9', {}).shown.map(item => ({ ...item })), nothing);
});
