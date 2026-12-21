// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
'use strict';
const assert = require('node:assert/strict');
const { verify, csv } = require('../ledger');
const { read } = require('../follow/ledger');
function inventory() {
  const ids = new Map();
  for (const [suite, count] of Object.entries({
    repeats: 160,
    birth: 120,
    renal: 120,
    fracture: 80,
    forms: 120,
  })) {
    const tasks = require('./' + suite).cases();
    assert.equal(tasks.length, count, suite);
    for (const t of tasks) {
      assert.ok(!ids.has(t.key), 'duplicate ' + t.key);
      ids.set(t.key, suite);
    }
  }
  assert.equal(ids.size, 600);
  return ids;
}
function collect(rows) {
  for (const row of rows) {
    assert.equal(row.scope, row.id.split('-')[0]);
    assert.ok(!('suite' in row));
    for (const field of ['observed', 'expected']) {
      const values = JSON.parse(row[field]);
      assert.ok(Array.isArray(values) && values.length > 0, row.id);
    }
    for (const field of Object.values(row)) assert.doesNotMatch(field, /^\s*[=+@-]/);
  }
  return verify(rows, inventory());
}
if (require.main === module) {
  const checked = collect(process.argv.slice(2).flatMap(read));
  for (const [suite, group] of Map.groupBy(checked, (t) => t.suite)) {
    const count = group.filter((r) => r.result === 'review').length;
    console.error(suite, group.length, 'cases,', count, 'review');
    if (count) process.exitCode = 1;
  }
  process.stdout.write(csv(checked));
}
module.exports = { collect, inventory };
