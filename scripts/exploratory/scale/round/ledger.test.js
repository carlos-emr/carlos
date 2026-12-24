// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
'use strict';
const { test } = require('node:test');
const assert = require('node:assert/strict');
const { inventory, collect } = require('./ledger');
const { compare } = require('./compare');
const { cases: repeats } = require('./repeats');
const { cases: births, reference, parseHeader } = require('./birth');
const { cases: renal } = require('./renal');
const { cases: forms } = require('./forms');
const { cases: fracture } = require('./fracture');
test('600 cases beyond both expansion ledgers with separate chart IDs', () => {
  const ids = inventory();
  assert.equal(ids.size, 600);
  for (const source of [require('../ledger'), require('../follow/ledger')]) {
    for (const k of source.inventory().keys()) assert.ok(!ids.has(k), k);
  }
  const groups = [repeats(), births(), renal(), forms()];
  const patients = new Set(groups.flat().map((t) => t.id));
  assert.equal(patients.size, 160 + 30 + 10 + 120);
  for (const id of patients) assert.ok(id >= 751000 && id < 752000);
});
test('require exactly one result per action and preserve review verdicts', () => {
  const rows = Array.from(inventory().keys(), (id) => ({
    id,
    scope: id.split('-')[0],
    metric: 'm',
    detail: 'd',
    expected: '[1]',
    observed: '[1]',
    result: 'pass',
  }));
  const replace = (props) => [{ ...rows[0], ...props }, ...rows.slice(1)];
  assert.equal(collect(rows).length, 600);
  assert.throws(() => collect(rows.slice(1)), /missing/);
  assert.throws(() => collect([...rows, rows[0]]), /duplicate/);
  assert.throws(() => collect(replace({ id: 'series-pilot' })), /unplanned/);
  assert.throws(() => collect(replace({ observed: '[0]' })), /verdict/);
  assert.throws(() => collect(replace({ observed: '[]', result: 'review' })));
  assert.throws(() => collect(replace({ detail: '=1+1' })));
  assert.equal(collect(replace({ observed: '[0]', result: 'review' }))[0].result, 'review');
});
test('independent interval intersection over occupied minutes and nonoverlapping appointment calendars', () => {
  const dates = new Set();
  for (const t of repeats()) {
    for (const d of new Set([...t.dates, t.blockedDate])) {
      assert.ok(!dates.has(d), d);
      dates.add(d);
    }
    const active = !['C', 'CS', 'CV', 'D'].includes(t.status);
    const overlap = t.dates.slice(1).includes(t.blockedDate) && t.end >= '10:00' && t.start < '10:30';
    assert.equal(t.blocked, active && overlap, t.key);
  }
  assert.equal(repeats().filter((t) => t.blocked).length, 60);
});
test('Gregorian reference rejects placeholders and checks birthday boundaries', () => {
  const model = (dob) => reference(dob, '2026-04-29');
  assert.equal(model(['2000', '02', '29']).age, 26);
  assert.equal(model(['2000', '4', '30']).age, 25);
  assert.equal(model(['2000', '4', '29']).age, 26);
  for (const dob of [
    ['1900', '02', '29'],
    ['2000', '04', '31'],
    ['0000', '00', '00'],
    ['1998', null, '10'],
    ['2020', '2', ''],
  ])
    assert.equal(model(dob), null);
  assert.equal(births().filter((t) => model(t.dob)).length, 40);
  assert.equal(parseHeader('rx', 'DOB: Pharmacy: Retail'), '');
  assert.equal(parseHeader('rx', 'DOB: Mar 1, 2001 Pharmacy:'), 'Mar 1, 2001');
  assert.equal(parseHeader('master', 'Female · 126 years · DOB: 0000-00-00'), '126 years');
  assert.equal(parseHeader('chart', '', '2024 years'), '2024 years');
  assert.equal(parseHeader('consult', 'Sample, Sample F 2026 New Consultation'), '2026');
});
test('12 ordered refresh transitions per patient include both boundaries, refusals and recovery', () => {
  const groups = Map.groupBy(renal(), (t) => t.id);
  assert.equal(groups.size, 10);
  for (const list of groups.values()) {
    assert.deepEqual(
      list.map((t) => t.calculated),
      [4, 5, null, 29, null, 30, 31, 23, null, 28, null, 49]
    );
    assert.equal(new Set(list.map((t) => t.at)).size, 12);
    assert.deepEqual(
      list.map((t) => t.at),
      list.map((t) => t.at).sort()
    );
  }
});
test('each eForm profile changes the answer and at least one other field', () => {
  const distinct = new Set();
  for (const t of forms()) {
    assert.notEqual(t.original[0], t.changed[0]);
    assert.notDeepEqual(t.original.slice(1), t.changed.slice(1));
    distinct.add(JSON.stringify([t.original, t.changed]).replace(/751\d{3}/g, 'ID'));
  }
  assert.equal(distinct.size, 120);
});
test('every sex, age band and T-score has one target, excluding the earlier harness examples', () => {
  const prior = ['F52', 'F54', 'F55', 'F67', 'M72', 'M90', 'F60'];
  const keys = new Set();
  for (const t of fracture()) {
    assert.ok(!prior.includes(t.sex + t.age));
    keys.add(t.sex + '-' + t.i + '-' + t.j);
  }
  assert.equal(keys.size, 80);
});
test('the comparator rejects missing and duplicate controls and keeps unavailable pages separate', () => {
  const controls = [...births(), ...fracture()].map((t) => ({
    id: t.key,
    app: 'OSCAR19',
    observed: t.view ? [200, true, ''] : [200, t.label.replace(/\s/g, ''), 'x', 1, 2],
  }));
  const primary = controls.map((r) => ({
    id: r.id,
    observed: JSON.stringify(r.id.startsWith('birth') ? [200, true, ''] : [2, 0, [1, 1, 1, 1, 1, 1], [], [], 'x']),
  }));
  assert.throws(() => compare(primary, controls.slice(1)), /missing/);
  assert.throws(() => compare(primary, [controls[1], ...controls.slice(1)]), /duplicate/);
  controls[0].observed = [500, false, 'unavailable'];
  const summary = compare(primary, controls);
  assert.equal(summary[0].comparison, 'OSCAR HTTP 500');
  assert.ok(summary.slice(1).every((t) => t.comparison === 'same'));
});
