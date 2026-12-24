// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Validate independently of the demo, then export the browser observations.
// No last-write-wins deduplication and no treating a stopped lane as a pass.
'use strict';
const fs = require('node:fs');
const assert = require('node:assert/strict');
const { planData } = require('./long-history');
const { groups } = require('./flowsheet');
const risk = require('./coronary');
const recall = require('./recall');
const controls = require('./recall-controls');

function inventory() {
  const ids = new Map();
  function add(id, suite) {
    assert.ok(!ids.has(id), 'duplicate plan ID ' + id);
    ids.set(id, suite);
  }
  for (const { key } of planData) for (const action of ['traverse', 'archive']) add(key + '-' + action, 'history');
  for (const { key } of recall.cases()) add(key, 'recall');
  for (const { key } of controls.cases()) add(key, 'controls');
  for (const [patient] of groups())
    for (const action of ['tail', 'limit', 'print']) add('sheet-' + patient + '-' + action, 'flowsheet');
  for (let i = 1; i <= 4; i++)
    for (const action of ['upload', 'summary', 'settle']) add('ra-week-' + i + '-' + action, 'remittance');
  for (let i = 1; i <= 400; i++) {
    add('follow-' + i, 'history-invoice');
    add('lookup-' + i, 'correction');
  }
  for (const { key } of risk.plan()) add(key, 'coronary');
  return ids;
}
function verify(rows, ids = inventory()) {
  const byKey = new Map();
  for (const row of rows) {
    const { id, result, expected, observed } = row;
    assert.ok(ids.has(id), 'unplanned ' + id);
    assert.ok(!byKey.has(id), 'duplicate result ' + id);
    for (const field of ['scope', 'metric', 'id', 'expected', 'observed', 'detail'])
      assert.ok(
        (typeof row[field] === 'string' && row[field].length > 0) || Number.isFinite(row[field]),
        id + ' missing ' + field
      );
    assert.equal(result, String(expected) === String(observed) ? 'pass' : 'review', id + ' verdict');
    byKey.set(id, row);
  }
  const missing = [...ids.keys()].filter((k) => !byKey.has(k));
  assert.ok(!missing.length, 'missing ' + missing.length + ' results, starting with ' + missing.slice(0, 5));
  return Array.from(ids, ([id, suite]) => ({ suite, ...byKey.get(id) }));
}
function csv(rows) {
  const fields = ['suite', 'id', 'scope', 'result', 'metric', 'expected', 'observed', 'detail'];
  const quote = (x) => '"' + String(x).replaceAll('"', '""') + '"';
  return [fields.join(','), ...rows.map((row) => fields.map((k) => quote(row[k])).join(','))].join('\n') + '\n';
}
function main(files) {
  const ids = inventory();
  if (files[0] === '--date-controls') {
    files.shift();
    ids.clear();
    for (const patient of [741000, 741002, 741004])
      for (const action of ['tail', 'limit', 'print']) ids.set('gap-sheet-' + patient + '-' + action, 'next-day');
  }
  const rows = verify(
    files.flatMap((file) =>
      fs
        .readFileSync(file, 'utf8')
        .split(/\r?\n/)
        .filter(Boolean)
        .map((line) => JSON.parse(line))
    ),
    ids
  );
  for (const [suite, entries] of Map.groupBy(rows, (r) => r.suite)) {
    const count = entries.filter((r) => r.result === 'review').length;
    console.error(suite, entries.length, 'cases,', count, 'review');
    if (count) process.exitCode = 1;
  }
  process.stdout.write(csv(rows));
}
if (require.main === module) {
  try {
    main(process.argv.slice(2));
  } catch (e) {
    console.error(e.message);
    process.exitCode = 2;
  }
}
module.exports = { inventory, verify, csv };
