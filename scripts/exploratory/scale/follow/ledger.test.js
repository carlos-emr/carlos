// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
'use strict';
const { test } = require('node:test');
const assert = require('node:assert/strict');
const { inventory, collect } = require('./ledger');
const { cases: labs, reportRows, extract, matchedControl } = require('./labs');
const { cases: rx } = require('./rx');
const { cases: phone, roster } = require('./phone');
const { cases: measures } = require('./measure');
const { cases: notes } = require('./notes');
const prior = require('../ledger');
test('500 distinct IDs beyond the earlier scale ledger, chart and accession isolation', () => {
  const ids = inventory();
  assert.equal(ids.size, 500);
  for (const key of prior.inventory().keys()) assert.ok(!ids.has(key));
  const charts = [...rx(), ...notes(), ...measures(), ...roster().flatMap((g) => g.members)].map((t) => t.id);
  assert.equal(charts.length, 340);
  assert.equal(new Set(charts).size, charts.length);
  assert.equal(new Set(labs().map((t) => t.accession)).size, 120);
  assert.equal(labs().filter(matchedControl).length, 15);
});
test('exclude retries, setup and unplanned results, require complete observations', () => {
  const rows = Array.from(inventory().keys(), (id) => ({
    id,
    scope: id.split('-')[0],
    metric: 'm',
    detail: 'd',
    expected: '[1]',
    observed: '[1]',
    result: 'pass',
  }));
  assert.equal(collect(structuredClone(rows)).length, 500);
  assert.throws(() => collect(rows.slice(1)), /missing/);
  assert.throws(() => collect([...rows, rows[0]]), /duplicate/);
  const replace = (props) => [{ ...rows[0], ...props }, ...rows.slice(1)];
  assert.throws(() => collect(replace({ id: 'move-751203' })), /unplanned/);
  assert.throws(() => collect(replace({ observed: '[]' })), /verdict/);
  assert.throws(() => collect(replace({ scope: 'lab' })));
  assert.throws(() => collect(replace({ observed: '', result: 'review' })), /missing/);
  assert.equal(collect(replace({ observed: '[0]', result: 'review' }))[0].result, 'review');
});
test('hour boundaries use dose starts, then one rounding of the quantity', () => {
  const byId = new Map(rx().map((t) => [t.key, t.qty]));
  assert.equal(byId.get('rx-half-Q12H-1D'), 1);
  assert.equal(byId.get('rx-half-Q12H-1.01D'), 2);
  assert.equal(byId.get('rx-mixed-Q8H-1.25D'), 6);
  assert.equal(byId.get('rx-liquid-Q6H-1.1W'), 78);
  assert.equal(new Set(rx().map((t) => t.sig)).size, 120);
});
test('active and inactive rosters partition the shared-number matches', () => {
  const tasks = phone();
  assert.equal(new Set(tasks.map((t) => t.term)).size, 40);
  for (const t of tasks.filter((x) => x.scope === 'all')) {
    const parts = tasks.filter((x) => x.term === t.term && x.scope !== 'all');
    assert.equal(parts.length, 2);
    assert.deepEqual(
      parts.flatMap((x) => x.expected).sort((a, b) => a - b),
      t.expected
    );
    assert.equal(t.expected.length, new Set(t.expected).size);
  }
  assert.deepEqual(tasks.find((x) => x.key === 'phone-343-prior-all').expected, [751200, 751201, 751202, 751207]);
});
test('first, last and dual overflows in every group, with independent observation times', () => {
  const groups = Map.groupBy(measures(), (t) => t.sheet);
  assert.equal(groups.size, 5);
  for (const tasks of groups.values()) {
    const flags = tasks.map((t) => t.fields.map((f) => Number(f.comment.length > 255)).join(''));
    assert.deepEqual([...new Set(flags)].sort(), ['00', '01', '10', '11']);
    for (const t of tasks) assert.notEqual(t.fields[0].at, t.fields[1].at);
  }
});
test('report extraction preserves the raw note tail, and cannot credit a comment on the wrong row', () => {
  const hex = Buffer.from('OBX|1|ST|X||4.25|mg/L||A|||F\r\nNTE|1|L|NOTE: Left | Right').toString('hex');
  assert.deepEqual(extract(hex), [['4.25', 'mg/L', 'A', 'F', 'Left | Right']]);
  const obs = labs().find((t) => t.layout === 'repeat').observations;
  const body =
    'Test Name(s) FU PROTEIN 4.25 A mg/L 2026-09-18 08:05 Control reviewed separately FU PROTEIN 2.75 N mg/L 2026-09-18 08:05 Review Repeat after rest today END OF REPORT';
  assert.deepEqual(reportRows(body, obs), [
    [true, true, 'Control reviewed separately'],
    [true, false, 'Review Repeat after rest today'],
  ]);
  const misplaced = reportRows(
    body.replace('Control reviewed separately ', '').replace('Review', 'Control reviewed separately Review'),
    obs
  );
  assert.equal(misplaced[0][2], '');
  assert.notEqual(misplaced[1][2], obs[1].comment);
});
