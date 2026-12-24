// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// One-shot opt-in runner. See docs/ui-tests/beta11-scale-7277.md.
'use strict';
const { spawnSync } = require('node:child_process');
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const { verify, csv } = require('./ledger');
const experiments = [
  ['remittance', { SCALE_LANES: '1', SCALE_IMPORT: 'yes', SCALE_SETTLE: 'yes' }],
  ['invoice-follow'],
  ['correction'],
  ['long-history', { SCALE_SEED: 'yes' }],
  ['flowsheet'],
  ['recall', { SCALE_SEED: 'yes' }],
  ['recall-controls', { SCALE_SEED: 'yes' }],
  ['coronary', { SCALE_LANES: '1' }],
];
function main(directory) {
  for (const k of ['QA_7277_DISPOSABLE', 'QA_7277_SCALE', 'QA_7277_FAMILY_MONTH'])
    assert.equal(process.env[k], 'yes', k);
  assert.notEqual(process.env.QA_7277_OSCAR19, 'yes');
  assert.ok(directory, 'Pass an unused result directory outside the repository');
  for (const k of ['LIMIT', 'CASE', 'SEED', 'IMPORT', 'SETTLE', 'PLAN', 'NEXT_DAY'])
    assert.ok(!process.env['SCALE_' + k], 'Full suite cannot use SCALE_' + k);
  fs.mkdirSync(directory, { mode: 0o700 });
  const results = [];
  for (const [name, options] of experiments) {
    console.error('Running ' + name);
    const file = path.join(directory, name + '.jsonl');
    const fd = fs.openSync(file, 'wx', 0o600);
    let child;
    try {
      child = spawnSync(process.execPath, [path.join(__dirname, name + '.js')], {
        env: { ...process.env, ...options },
        stdio: ['ignore', fd, 'inherit'],
      });
    } finally {
      fs.closeSync(fd);
    }
    if (child.error) throw child.error;
    assert.ok([0, 1].includes(child.status), name + ' incomplete, inspect stderr and the saved observations');
    const rows = fs
      .readFileSync(file, 'utf8')
      .split(/\r?\n/)
      .filter(Boolean)
      .map((line) => JSON.parse(line));
    assert.ok(
      rows.length && child.status === Number(rows.some((row) => row.result === 'review')),
      name + ' exit mismatch'
    );
    results.push(...rows);
  }
  const checked = verify(results);
  fs.writeFileSync(path.join(directory, 'results.csv'), csv(checked), { flag: 'wx', mode: 0o600 });
  const failures = checked.filter((r) => r.result === 'review').length;
  console.error(checked.length + ' observations, ' + failures + ' to review');
  if (failures) process.exitCode = 1;
}
if (require.main === module) {
  try {
    main(process.argv[2]);
  } catch (e) {
    console.error(e.message);
    process.exitCode = 2;
  }
}
