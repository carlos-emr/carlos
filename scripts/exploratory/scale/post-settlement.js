// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Reuse #7278's Report Center and simulation runners without changing their
// pre-generation or immediately-after-generation expectations.
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const { csv } = require('./ledger');
function verifyReports(center, simulations) {
  const checks = [];
  assert.equal(center.length, 45);
  assert.equal(simulations.length, 50);
  for (const r of [...center, ...simulations]) {
    assert.equal(r.app, 'CARLOS');
    const scope = r.action || 'simulation';
    const id = scope + '-' + r.label.replaceAll(' ', '-');
    const monthly = r.label === 'month';
    const result = (metric, expected, observed) => {
      checks.push({
        suite: 'post-settlement',
        id,
        scope,
        metric,
        expected,
        observed,
        detail: r.first + ' through ' + r.end,
        result: expected === observed ? 'pass' : 'review',
      });
    };
    if (!r.action) {
      // No more open public lines in any of the 50 windows.
      result(
        'HTTP, lines, errors, total cents, eligible lines',
        '200 / 0 / 0 / 0 / 0',
        [r.http, r.count, r.errors, Math.round(100 * Number(r.total)), r.inclusive].join(' / ')
      );
    } else {
      const n = monthly && scope === 'unsettled' ? 127 : monthly && scope === 'billed' ? 24 : r.expected;
      const fee = scope === 'flu' ? r.allFees : '-';
      result(
        'HTTP, expected by SQL, shown, matched, flu total',
        [200, n, n, n, fee].join(' / '),
        [r.http, r.expected, r.shown, r.matched, r.fluTotal || '-'].join(' / ')
      );
    }
  }
  assert.equal(new Set(checks.map((c) => c.id)).size, 95);
  for (const id of ['unsettled-month', 'billed-month', 'simulation-month'])
    assert.ok(checks.some((c) => c.id === id));
  return checks;
}
if (require.main === module) {
  try {
    const read = (file) =>
      fs
        .readFileSync(file, 'utf8')
        .trim()
        .split(/\r?\n/)
        .map((line) => JSON.parse(line));
    const results = verifyReports(read(process.argv[2]), read(process.argv[3]));
    process.stdout.write(csv(results));
    if (results.some((r) => r.result !== 'pass')) process.exitCode = 1;
  } catch (e) {
    console.error(e.message);
    process.exitCode = 2;
  }
}
module.exports = { verifyReports };
