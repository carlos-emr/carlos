// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
'use strict';
const fs = require('node:fs');
const assert = require('node:assert/strict');
const { verify, csv } = require('../ledger');
function inventory() {
  const planned = new Map();
  for (const [file, count] of Object.entries({ rx: 120, phone: 120, notes: 80, labs: 120, measure: 60 })) {
    const tasks = require('./' + file).cases();
    assert.equal(tasks.length, count, file);
    for (const { key } of tasks) {
      assert.ok(!planned.has(key), 'duplicate ' + key);
      planned.set(key, file);
    }
  }
  assert.equal(planned.size, 500);
  return planned;
}
function collect(rows) {
  const checked = verify(rows, inventory());
  for (const row of checked) {
    assert.equal(row.scope, row.id.split('-')[0]);
    for (const key of ['expected', 'observed']) assert.ok(Array.isArray(JSON.parse(row[key])));
    if (row.scope === 'phone') row.detail = 'Search ' + row.detail;
    for (const field of Object.values(row)) assert.doesNotMatch(field, /^\s*[=+@-]/, 'unsafe spreadsheet start');
  }
  return checked;
}
function read(file) {
  return fs
    .readFileSync(file, 'utf8')
    .split(/\r?\n/)
    .filter(Boolean)
    .map((s) => JSON.parse(s));
}
if (require.main === module) {
  const checked = collect(process.argv.slice(2).flatMap(read));
  for (const [name, group] of Map.groupBy(checked, (r) => r.suite)) {
    const count = group.filter((r) => r.result === 'review').length;
    console.error(name, group.length, 'cases,', count, 'review');
    if (count) process.exitCode = 1;
  }
  process.stdout.write(csv(checked));
}
module.exports = { inventory, collect, read };
