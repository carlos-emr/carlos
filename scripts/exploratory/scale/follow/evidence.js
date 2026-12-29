// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Check coverage of the independently reopened reports and matched controls.
// Reject duplicates even when the observations agree.
'use strict';
const assert = require('node:assert/strict');
const { read } = require('./ledger');
const { matchedControl, cases, reportRows } = require('./labs');
const { verify, csv } = require('../ledger');
function reports(carlos, oscar, original) {
  const labs = cases();
  const matched = labs.filter(matchedControl);
  const index = (rows) => new Map(rows.map((r) => [r.id, r]));
  const primary = index(verify(original, new Map(labs.map((t) => [t.key, 'labs']))));
  const output = [];
  for (const [app, rows, planned] of [
    ['CARLOS', carlos, labs],
    ['OSCAR19', oscar, matched],
  ]) {
    const saved = index(rows);
    assert.equal(rows.length, planned.length);
    assert.equal(saved.size, planned.length);
    for (const t of planned) {
      const row = saved.get(t.key);
      assert.ok(row, t.key);
      assert.equal(row.app, app);
      assert.equal(row.status, 200);
      assert.equal(row.accession, t.accession);
      const { table, orderTimes, observationTimes } = row;
      const shown = table.match(/\d{4}-\d\d-\d\d \d\d:\d\d/g) || [];
      assert.equal(shown.length, 2, t.key);
      assert.equal(observationTimes.length, 2);
      if (app === 'CARLOS') {
        const segments = reportRows(table, t.observations);
        assert.deepEqual(
          segments,
          JSON.parse(primary.get(t.key).observed).slice(5, 7),
          t.key + ' changed when reopened'
        );
      }
      const expected = t.observations.map((o) => o.time);
      const times = shown.every((s, i) => s === expected[i]);
      const comments = t.observations.every((o) => table.includes(o.comment));
      output.push({
        app,
        id: t.key,
        accession: t.accession,
        orderTimes: JSON.stringify(orderTimes),
        observationTimes: JSON.stringify(observationTimes),
        expected: expected.join(' / '),
        displayed: shown.join(' / '),
        times,
        comments,
        table,
      });
    }
  }
  return output;
}
function summarize(rows) {
  for (const [app, group] of Map.groupBy(rows, (r) => r.app)) {
    const bad = (key) => group.filter((r) => !r[key]).length;
    console.error(
      app,
      group.length,
      'time mismatch',
      bad('times'),
      'comment mismatch',
      bad('comments'),
      'both',
      group.filter((r) => !r.times && !r.comments).length
    );
  }
  const keys = Object.keys(rows[0]);
  return (
    [
      keys.join(','),
      ...rows.map((row) => keys.map((k) => '"' + String(row[k]).replaceAll('"', '""') + '"').join(',')),
    ].join('\n') + '\n'
  );
}
if (require.main === module) {
  const [mode, ...files] = process.argv.slice(2);
  if (mode === 'labs') {
    const [c, o, ...runs] = files;
    process.stdout.write(summarize(reports(read(c), read(o), runs.flatMap(read))));
  } else {
    assert.equal(mode, 'copy');
    const ids = new Map(['ASTH', 'COPD', 'chf', 'diab2', 'hyptension'].map((s) => ['copy-' + s, 'copy']));
    process.stdout.write(csv(verify(files.flatMap(read), ids)));
  }
}
module.exports = { reports };
