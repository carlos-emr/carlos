// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
'use strict';
const { test } = require('node:test');
const assert = require('node:assert/strict');
const { inventory, verify, csv } = require('./ledger');
const { plan, expected } = require('./coronary');
const { shift, cases } = require('./recall');
const { planData } = require('./long-history');
const { groups } = require('./flowsheet');

test('count user operations once and exclude the paired recall retests from growth', () => {
  const ids = inventory();
  assert.equal(ids.size, 3123);
  assert.deepEqual(
    Object.fromEntries(
      Array.from(
        Map.groupBy(ids.values(), (v) => v),
        ([k, v]) => [k, v.length]
      )
    ),
    {
      history: 720,
      recall: 480,
      controls: 15,
      flowsheet: 96,
      remittance: 12,
      'history-invoice': 400,
      correction: 400,
      coronary: 1000,
    }
  );
  assert.ok(ids.size - 15 >= 1950);
});
test('all histories span pages and leave two selectable measurements at the end', () => {
  assert.equal(
    planData.reduce((s, r) => s + r.count, 0),
    42768
  );
  assert.ok(planData.every((r) => r.count > 50 && r.count % 50 !== 1));
  assert.equal(groups().length, 32);
});
test('month end, leap year and daylight saving boundaries preserve the calendar day when possible', () => {
  assert.equal(shift('2024-02-29', 24), '2026-02-28');
  assert.equal(shift('2024-08-31', -6), '2024-02-29');
  assert.equal(shift('2022-03-13', 6), '2022-09-13');
  assert.equal(cases().length, 480);
});
test('each age pair holds the other six factors fixed and uses every pressure/cholesterol cell', () => {
  const jobs = plan();
  for (let i = 0; i < jobs.length; i += 2) {
    const { age: a, key: k1, ...left } = jobs[i],
      { age: b, key: k2, ...right } = jobs[i + 1];
    assert.deepEqual(left, right);
    assert.notEqual(k1, k2);
    assert.ok(b === a + 1 || (a === 20 && b === 79));
  }
  for (const group of Map.groupBy(jobs, (t) => t.sex + t.age).values()) {
    assert.equal(new Set(group.map((t) => t.chol + '-' + t.bp)).size, 25);
  }
});
test('male threshold follows the application contract, separately from the displayed percentage', () => {
  const base = { sex: 'M', age: 35, hdl: 1, chol: 1, bp: 3, therapy: 1, smoke: 1 };
  assert.match(expected(base), /^12 \/ LOW \/ 10%/);
  assert.match(expected({ ...base, bp: 5 }), /^13 \/ MODERATE \/ 12%/);
});
const row = {
  id: 'first',
  scope: 'x',
  metric: 'a "label", two',
  expected: 0,
  observed: 0,
  result: 'pass',
  detail: 'test',
};
const second = { ...row, id: 'second', observed: 2, result: 'review' };
const ids = new Map([
  ['first', 'a'],
  ['second', 'b'],
]);
test('incomplete, duplicate, out-of-plan and misreported results cannot masquerade as coverage', () => {
  assert.throws(() => verify([row], ids), /missing/);
  assert.throws(() => verify([row, row], ids), /duplicate/);
  assert.throws(() => verify([row, { ...second, id: 'extra' }], ids), /unplanned/);
  assert.throws(() => verify([row, { ...second, result: 'pass' }], ids), /verdict/);
  assert.throws(() => verify([row, { ...second, expected: null }], ids), /missing expected/);
});
test('CSV escapes cells, restores plan order and retains a failure', () => {
  const rows = verify([second, row], ids);
  assert.deepEqual(
    rows.map((x) => x.id),
    ['first', 'second']
  );
  assert.ok(csv(rows).includes('"a ""label"", two"'));
  assert.ok(csv(rows).includes('"review"'));
});
