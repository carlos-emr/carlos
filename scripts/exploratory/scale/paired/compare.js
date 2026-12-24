// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Compare both applications to a shared hypothesis, separately from agreement.
// All inputs come from disposable demos. Reject incomplete and duplicate runs.
'use strict';
const fs = require('node:fs');
const assert = require('node:assert/strict');
const { isDeepStrictEqual: same } = require('node:util');
const sheets = require('./sheets');
const range = (n) => Array.from({ length: n }, (_, i) => i + 1);
const keys = (rows) => rows.map((r) => r.key);
function manifest() {
  const ids = [
    ...keys(require('../recall').cases()),
    ...keys(require('../recall-controls').cases()),
    ...keys(require('./boundaries').cases()),
    ...keys(require('../coronary').plan()),
    ...range(4).map((i) => 'ra-week-' + i),
    'settlement-codes',
    ...keys(require('./settlement-read').plan()),
    'search-claim-only',
    ...range(400).map((i) => 'invoice-' + i),
    ...keys(require('./dictionary').cases),
    ...sheets.tasks().flatMap((t) => sheets.actions.map((a) => t.key + '-' + a)),
  ];
  assert.equal(new Set(ids).size, ids.length);
  return ids;
}
const unavailable = 'HTTP 404 / no sheet';
function pair(rows, ids = manifest()) {
  const allowed = new Set(ids),
    C = new Map(),
    O = new Map();
  for (const row of rows) {
    const { app, id, area, expected, observed } = row;
    assert.ok(['CARLOS', 'OSCAR19'].includes(app), 'Unknown application');
    assert.ok(allowed.has(id), 'Unexpected case ' + id);
    assert.ok(area && expected !== undefined && observed !== undefined, 'Malformed ' + id);
    const map = app === 'CARLOS' ? C : O;
    assert.ok(!map.has(id), 'Duplicate ' + app + ' ' + id);
    map.set(id, row);
  }
  const blocked = O.get('diab2-8-initial')?.observed === unavailable;
  return ids.map((id) => {
    const c = C.get(id),
      o = O.get(id);
    assert.ok(c, 'Missing CARLOS ' + id);
    assert.notEqual(c.observed, unavailable);
    const skip = blocked && id.startsWith('diab2-8-');
    if (skip) {
      if (id !== 'diab2-8-initial') assert.ok(!o, 'Unexpected observation on blocked route ' + id);
    } else {
      assert.ok(o, 'Missing OSCAR19 ' + id);
      assert.equal(o.area, c.area, id);
      assert.deepEqual(o.expected, c.expected, 'Different hypotheses ' + id);
    }
    const verdict = (r) => (same(r.expected, r.observed) ? 'match' : 'review');
    return {
      id,
      area: c.area,
      expected: c.expected,
      CARLOS: c.observed,
      OSCAR19: skip ? o?.observed || 'not run' : o.observed,
      carlosCheck: verdict(c),
      oscarCheck: skip ? 'unavailable' : verdict(o),
      agreement: skip ? 'unavailable' : same(c.observed, o.observed) ? 'same' : 'different',
      carlosDetail: c.detail,
      oscarDetail: o?.detail || '',
    };
  });
}
function csv(records) {
  function escape(value) {
    const val = typeof value === 'string' ? value : JSON.stringify(value);
    return '"' + val.replaceAll('"', '""') + '"';
  }
  const header = Object.keys(records[0]);
  return (
    [header, ...records.map((r) => header.map((k) => r[k]))].map((row) => row.map(escape).join(',')).join('\n') +
    '\n'
  );
}
const read = (file) =>
  fs
    .readFileSync(file, 'utf8')
    .trim()
    .split(/\r?\n/)
    .map((line) => JSON.parse(line));
if (require.main === module) {
  const results = pair(process.argv.slice(2).flatMap(read));
  process.stdout.write(csv(results));
  const count = (k) => results.reduce((m, r) => ({ ...m, [r[k]]: (m[r[k]] || 0) + 1 }), {});
  console.error({
    rows: results.length,
    carlos: count('carlosCheck'),
    oscar: count('oscarCheck'),
    agreement: count('agreement'),
  });
  if (
    process.env.PAIR_STRICT === 'yes' &&
    results.some((r) => r.carlosCheck !== 'match' || r.oscarCheck !== 'match' || r.agreement !== 'same')
  )
    process.exitCode = 1;
}
module.exports = { pair, csv, read, manifest };
