// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
'use strict';
const { test } = require('node:test');
const assert = require('node:assert/strict');
const { pair, manifest, csv } = require('./compare');
const { series } = require('./sheets');
const { cases } = require('./boundaries');
const sample = (app, id = 'example', observed = 'hidden') => ({
  app,
  id,
  area: 'test',
  expected: 'shown',
  observed,
  detail: '',
});
const c = sample('CARLOS'),
  o = sample('OSCAR19');
test('a shared failure remains visible even when both applications agree', () => {
  const [r] = pair([o, c], ['example']);
  assert.equal(r.agreement, 'same');
  assert.equal(r.carlosCheck, 'review');
  assert.equal(r.oscarCheck, 'review');
});
test('missing, unexpected, duplicate and incomparable results fail closed', () => {
  for (const inputs of [
    [c],
    [o],
    [o, c, c],
    [{ ...o, app: 'other' }, c],
    [{ ...o, id: 'another' }, c],
    [{ ...o, area: 'another' }, c],
    [{ ...o, expected: 'other' }, c],
    [{ ...o, observed: undefined }, c],
  ])
    assert.throws(() => pair(inputs, ['example']));
});
test('only an explicit OSCAR diabetes 404 blocks the unvisited actions', () => {
  const ids = ['diab2-8-initial', 'diab2-8-recent'];
  const rows = [...ids.map((id) => sample('CARLOS', id)), sample('OSCAR19', ids[0], 'HTTP 404 / no sheet')];
  const result = pair(rows, ids);
  assert.deepEqual(
    result.map((r) => r.oscarCheck),
    ['unavailable', 'unavailable']
  );
  assert.equal(result[1].OSCAR19, 'not run');
  assert.throws(() => pair([...rows, sample('OSCAR19', ids[1])], ids));
  assert.throws(() => pair([...rows.slice(0, 2), sample('OSCAR19', ids[0], 'HTTP 500')], ids));
});
test('the complete manifest has unique paired keys and all published codes', () => {
  const ids = manifest();
  assert.equal(ids.length, 2181);
  assert.equal(ids.filter((k) => k.startsWith('explanation-')).length, 224);
  for (const code of ['33', 'W3', '55', 'I2']) assert.ok(ids.includes('explanation-' + code));
  for (const code of ['AD', 'A2']) assert.ok(!ids.includes('explanation-' + code));
});
test('readings on the upper boundary span midnight, afternoon and last minute', () => {
  const values = series(197);
  assert.equal(values.length, 591);
  assert.deepEqual(
    values.filter((v) => v[2].startsWith('2026-07-22')).map((v) => v[2].slice(-8)),
    ['12:45:00', '00:00:00', '23:59:00']
  );
  assert.ok(!values.some((v) => v[2].startsWith('2026-07-23')));
});
test('ten-year boundary is exclusive and future procedures are excluded', () => {
  const fobt = cases().filter((c) => c.type === 'FOBT');
  assert.deepEqual(
    fobt.map((r) => r.expected.slice(5, 9)),
    [
      ['up to date', 'up to date', 'ineligible', 'ineligible'],
      ['up to date', 'up to date', 'up to date', 'ineligible'],
      ['ineligible', 'up to date', 'up to date', 'up to date'],
    ]
  );
});
test('CSV preserves nested observations and quoted descriptions', () => {
  assert.equal(
    csv([{ id: 'case', detail: ['a', 'b'], text: '"x",y' }]),
    '"id","detail","text"\n"case","[""a"",""b""]","""x"",y"\n'
  );
});
test('remittances use the selected provider with no field shifts', () => {
  const { makeFile } = require('../remittance');
  const { cases } = require('./settlement');
  for (const ohip of [undefined, '960729']) {
    const week = { ohip, claims: cases, marker: 'FAKE-7277-RA-PAID', date: '20261209' };
    const { bytes, net } = makeFile(week);
    const rows = bytes.toString('ascii').trimEnd().split('\r\n');
    assert.equal(net, 13880);
    assert.equal(rows.length, 21);
    assert.ok(rows.slice(0, -1).every((r) => r.length === 79));
    assert.ok(rows[0].startsWith(ohip ? 'HR1V030000096072900  20261209' : 'HR1V030000096072800  20261209'));
    assert.ok(rows[1].startsWith('HR4' + cases[0].claimNo + (ohip ? '196072900' : '196072800')));
    assert.equal(rows[4].trimEnd().slice(-2), '33');
    assert.equal(rows[6].trimEnd().slice(-2), 'W3');
  }
});
