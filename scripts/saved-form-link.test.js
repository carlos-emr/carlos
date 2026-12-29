/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const test = require('node:test');
const { savedFormAddress } = require('./lib/saved-form-link');

const registered = (...names) => ({ rows: query => {
  assert.match(query, /WHERE form_table='formFake'$/);
  return names.map(name => [name]);
} });

test('a saved form has the first registered name of its table, not the name of the check', () => {
  assert.equal(savedFormAddress(registered('FAKE-PW1 BCNB', 'BC-NewBorn'), 'formFake'), '/form/forwardshortcutname?formname=BC-NewBorn&');
  assert.equal(savedFormAddress(registered('PeriMenopausal', 'FAKE-PW1 PERI'), 'formFake'), '/form/forwardshortcutname?formname=FAKE-PW1+PERI&');
});

test('a name is written as Java encodes it', () => {
  assert.equal(savedFormAddress(registered('A & B/C'), 'formFake'), '/form/forwardshortcutname?formname=A+%26+B%2FC&');
});

test('a table without a registration is a fault of the check', () => {
  assert.throws(() => savedFormAddress(registered(), 'formFake'), /No form is registered for formFake/);
});
