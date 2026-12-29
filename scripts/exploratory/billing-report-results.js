// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Run with "month", "center" or "simulation", then the two JSONL files in CARLOS, OSCAR order.
'use strict';
const { readFileSync } = require('node:fs');
const assert = require('node:assert/strict');
const [mode, ...files] = process.argv.slice(2);
assert.ok(['month', 'simulation', 'center'].includes(mode));
assert.equal(files.length, 2);
const apps = ['CARLOS', 'OSCAR19'];
const center = mode === 'center';
const monthly = mode === 'month';
const csv = (values) =>
  console.log(values.map((v) => '"' + String(v ?? '').replaceAll('"', '""') + '"').join(','));
const [c, o] = files.map((file, i) => {
  const data = readFileSync(file, 'utf8')
    .trim()
    .split('\n')
    .map((line) => JSON.parse(line));
  const rows = new Map();
  for (const r of data) {
    assert.equal(r.app, apps[i]);
    assert.equal(r.http, 200);
    const key = center ? r.label + ' ' + r.action : monthly ? r.label : r.name;
    assert.ok(key && !rows.has(key));
    rows.set(key, r);
  }
  assert.equal(rows.size, process.env.MONTH_AFTER_FILE === 'yes' ? (center ? 5 : 1) : center ? 45 : 50);
  return rows;
});
function windowResult(r) {
  assert.ok(r.count && r.errors && r.total, r.label + ' incomplete');
  const exact = ['inclusive', 'exclusive'].filter((k) => Number(r.count) === r[k] && r.total === r[k + 'Sum']);
  return [
    r.count,
    r.errors,
    r.total,
    r.inclusive,
    r.inclusiveSum,
    r.exclusive,
    r.exclusiveSum,
    exact.join(' and ') || 'neither',
  ];
}
function simResult(r) {
  return [r.count, r.errors, r.codes.join(' '), r.verdict];
}
function centerResult(r) {
  return [r.expected, r.shown, r.matched, r.message, r.allFees, r.fluTotal];
}
const fields = center
  ? ['expected', 'shown', 'matched', 'screen', 'expected flu invoice total', 'displayed flu invoice total']
  : monthly
    ? [
        'services',
        'errors',
        'amount',
        'inclusive services',
        'inclusive amount',
        'after start services',
        'after start amount',
        'matches',
      ]
    : ['services', 'errors', 'visible codes', 'verdict'];
csv([
  'Scenario',
  ...(monthly || center ? ['From', 'To'] : []),
  ...apps.flatMap((app) => fields.map((field) => app + ' ' + field)),
]);
for (const [name, l] of c) {
  const r = o.get(name);
  assert.ok(r, name);
  if (monthly || center) {
    assert.equal(l.first, r.first);
    assert.equal(l.end, r.end);
    const result = center ? centerResult : windowResult;
    csv([name, l.first, l.end, ...result(l), ...result(r)]);
  } else csv([name, ...simResult(l), ...simResult(r)]);
}
