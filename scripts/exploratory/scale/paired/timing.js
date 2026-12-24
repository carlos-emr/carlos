// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Two sequential runs per application, order C O O C. Keep the browser
// navigation time separate from the whole action including visible IDs.
'use strict';
const { read, csv } = require('./compare');
const assert = require('node:assert/strict');
const order = ['CARLOS', 'OSCAR19', 'OSCAR19', 'CARLOS'];
function timings(files) {
  const baseline = new Map();
  const ids = [8, 197].flatMap((n) =>
    ['initial', 'recent', 'historical'].map((action) => 'hyptension-' + n + '-' + action)
  );
  assert.equal(files.length, order.length);
  return files.flatMap((file, k) => {
    const results = read(file);
    assert.deepEqual(
      results.map((r) => r.id),
      ids
    );
    return results.map(({ app, id, detail, expected, observed }) => {
      assert.equal(app, order[k]);
      const { rows, elapsedMs, loadMs } = detail;
      assert.ok(elapsedMs > 0 && loadMs > 0);
      const name = app + '-' + id;
      if (baseline.has(name)) assert.deepEqual([expected, observed], baseline.get(name));
      baseline.set(name, [expected, observed]);
      return { sequence: k + 1, app, id, rows, elapsedMs, loadMs, expected, observed };
    });
  });
}
if (require.main === module) process.stdout.write(csv(timings(process.argv.slice(2))));
