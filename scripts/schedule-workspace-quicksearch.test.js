/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * Schedule Workspace (#7452): the quick search's rules, ported from the legacy day sheet. The
 * pending booking another schedule page leaves in sessionStorage holds scheduling coordinates
 * only; anything else in it is refused. All values below are FAKE.
 */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const quickSearch = require('../src/main/webapp/js/schedule-workspace/workspace-quicksearch');

test('detectSearchType infers the search the legacy page infers', () => {
  const cases = {
    'FAKE, ALEX': 'name', 'fake': 'name', '19800101': 'dob', '1980010': 'phone', '(555) 010-0000': 'phone',
    '555-0100': 'phone', 'ON1234567890': 'hin', 'AB1234': 'hin', 'ABCDE1234': 'name', '12 Fake Street': 'address',
    'fake 12': 'name'
  };
  for (const [query, type] of Object.entries(cases)) {
    assert.equal(quickSearch.detectSearchType(query), type, query);
  }
});

test('endTime is the start plus the duration less a minute, wrapping at midnight', () => {
  assert.equal(quickSearch.endTime('09:00', 15), '09:14');
  assert.equal(quickSearch.endTime('9:45', '30'), '10:14');
  assert.equal(quickSearch.endTime('23:50', 15), '00:04');
  assert.equal(quickSearch.endTime('00:00', 1), '00:00');
});

test('bookingUrl builds the legacy booking form address', () => {
  const url = quickSearch.bookingUrl('/carlos', {demographicNo: 42, providerNo: '101', year: 2026, month: 3, day: 7,
    startTime: '09:00', endTime: '09:14', duration: 15});
  assert.equal(url, '/carlos/appointment/addappointment?demographic_no=42&provider_no=101&bFirstDisp=true'
    + '&year=2026&month=03&day=07&start_time=09%3A00&end_time=09%3A14&duration=15');
  const noPatient = quickSearch.bookingUrl('/carlos', {providerNo: '101', year: 2026, month: 12, day: 21,
    startTime: '09:00', duration: 15});
  assert.equal(new URL(noPatient, 'https://clinic.example').searchParams.has('demographic_no'), false);
  assert.equal(new URL(noPatient, 'https://clinic.example').searchParams.get('end_time'), '');
});

function storage(value) {
  const items = new Map(value === undefined ? [] : [['carlosPendingAppt', value]]);
  return {items, getItem: key => (items.has(key) ? items.get(key) : null), removeItem: key => items.delete(key)};
}

const pending = {demographicNo: 42, providerNo: '101', startTime: '09:00', endTime: '09:14', duration: 15,
  year: 2026, month: 12, day: 21};

test('takePending returns a well-formed booking once and removes it', () => {
  const store = storage(JSON.stringify(pending));
  assert.deepEqual(quickSearch.takePending(store), pending);
  assert.equal(store.items.size, 0);
  assert.equal(quickSearch.takePending(store), null);
});

test('takePending refuses a malformed booking and still removes it', () => {
  const bad = [
    '{', 'null', '"x"', JSON.stringify(Object.assign({}, pending, {startTime: '9am'})),
    JSON.stringify(Object.assign({}, pending, {providerNo: '../x'})),
    JSON.stringify(Object.assign({}, pending, {providerNo: '<b>'})),
    JSON.stringify(Object.assign({}, pending, {year: 26})),
    JSON.stringify(Object.assign({}, pending, {month: '1x'})),
    JSON.stringify(Object.assign({}, pending, {day: 123})),
    JSON.stringify(Object.assign({}, pending, {duration: 'long'})),
    JSON.stringify(Object.assign({}, pending, {demographicNo: 'FAKE'}))
  ];
  for (const raw of bad) {
    const store = storage(raw);
    assert.equal(quickSearch.takePending(store), null, raw);
    assert.equal(store.items.size, 0, raw);
  }
  const withoutPatient = Object.assign({}, pending);
  delete withoutPatient.demographicNo;
  assert.deepEqual(quickSearch.takePending(storage(JSON.stringify(withoutPatient))), withoutPatient);
});

test('takePending reports nothing when storage is unavailable', () => {
  assert.equal(quickSearch.takePending({getItem() {throw new Error('SecurityError');}}), null);
  assert.equal(quickSearch.takePending(storage()), null);
});
