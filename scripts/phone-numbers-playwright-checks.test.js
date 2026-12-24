/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { isUpdate, isPharmacyWrite, assertProtected, withoutReader } = require('./phone-numbers-playwright-checks');

function request(path, method = 'POST') {
  return { url: () => 'http://127.0.0.1:8080/carlos' + path, method: () => method };
}

test('only the patient update and modifying pharmacy requests count as writes', () => {
  const patient = '/demographic/DemographicUpdate';
  const ajax = '/rx/managePharmacy?method=';
  assert.equal(isUpdate(request(patient)), true);
  assert.equal(isUpdate(request(patient + '?a=b')), true);
  assert.equal(isUpdate(request(patient, 'GET')), false);
  assert.equal(isUpdate(request(patient + 'History')), false);
  assert.equal(isPharmacyWrite(request(ajax + 'add')), true);
  assert.equal(isPharmacyWrite(request(ajax + 'save')), true);
  assert.equal(isPharmacyWrite(request(ajax + 'save', 'GET')), false);
  assert.equal(isPharmacyWrite(request(ajax + 'getPharmacyInfo')), false);
});

test('a protected save must include the token in its body or headers', async () => {
  const post = (text, headers = {}) => ({postData: () => text, allHeaders: async () => headers});
  await assertProtected(post('CSRF-TOKEN=synthetic'));
  await assertProtected(post('', {'csrf-token': 'synthetic'}));
  await assert.rejects(assertProtected(post('CSRF-TOKEN=')), /missing its CSRF token/);
});

test('server-only checks block just the reader and always restore the route', async () => {
  let restored = false;
  let installed;
  const page = {
    route: async (pattern, handler) => {
      assert.match('/carlos/share/javascript/carlosPhoneInput.js?rev=2', pattern);
      assert.doesNotMatch('/carlos/share/javascript/other.js', pattern);
      installed = handler;
    },
    reload: async () => installed({fulfill: response => assert.equal(response.body, '')}),
    evaluate: async () => true,
    unroute: async (_, handler) => { restored = installed === handler; },
  };
  await assert.rejects(withoutReader(page, async () => { throw new Error('fixture failure'); }), /fixture failure/);
  assert.equal(restored, true);
  page.reload = async () => {};
  await assert.rejects(withoutReader(page, async () => {}), /still active/);
});

test('letterhead assertions distinguish stored fixture bytes from readable text', () => {
  const { shownPhone } = require('./lib/phone-fixture');
  assert.equal(shownPhone(null), '');
  assert.equal(shownPhone('old switchboard'), 'old switchboard');
  assert.equal(shownPhone('+16135550174'), '613-555-0174');
  assert.equal(shownPhone('+16135550175;ext=0012'), '613-555-0175 ext. 0012');
});
