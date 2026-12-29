// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
'use strict';
const assert = require('node:assert/strict');
const { read } = require('../follow/ledger');
const { collect } = require('./ledger');
const birth = require('./birth'),
  fracture = require('./fracture');
function compare(primary, controls) {
  const inputs = [...birth.cases(), ...fracture.cases()];
  const carlos = new Map(primary.map((r) => [r.id, r]));
  const oscar = new Map(controls.map((r) => [r.id, r]));
  assert.equal(inputs.length, 200);
  assert.equal(controls.length, inputs.length, 'missing or extra controls');
  assert.equal(oscar.size, inputs.length, 'duplicate control');
  return inputs.map((t) => {
    const row = carlos.get(t.key),
      old = oscar.get(t.key);
    assert.ok(row && old, t.key);
    assert.equal(old.app, 'OSCAR19');
    const v = JSON.parse(row.observed);
    const before = t.view ? old.observed : old.observed.slice(1);
    const after = t.view ? v : [t.label.replace(/\s/g, ''), v[5], v[2][t.j + 1], v[0]];
    assert.equal(before.length, after.length, t.key);
    assert.ok(!before.includes('unread'), t.key);
    assert.ok(!after.includes('undetected'), t.key);
    const same = JSON.stringify(before).toLowerCase() === JSON.stringify(after).toLowerCase();
    return {
      id: t.key,
      detail: row.detail,
      metric: t.view ? row.metric : 'T-score / heading / cell / probability',
      carlos: JSON.stringify(after),
      oscar19: JSON.stringify(before),
      comparison: t.view && before[0] !== 200 ? 'OSCAR HTTP ' + before[0] : same ? 'same' : 'different',
      carlosResult: row.result,
    };
  });
}
function exportTable(rows) {
  const keys = Object.keys(rows[0]);
  const quote = (x) => '"' + String(x).replaceAll('"', '""') + '"';
  return [keys.join(','), ...rows.map((row) => keys.map((k) => quote(row[k])).join(','))].join('\n') + '\n';
}
if (require.main === module) {
  const [control, ...files] = process.argv.slice(2);
  const rows = compare(collect(files.flatMap(read)), read(control));
  for (const [k, group] of Map.groupBy(rows, (r) => r.comparison)) console.error(k, group.length);
  process.stdout.write(exportTable(rows));
}
module.exports = { compare };
