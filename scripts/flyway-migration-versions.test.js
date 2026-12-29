/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const {readMigrations, versionOf} = require('./lib/flyway-ledger');
const root = path.join(__dirname, '..', 'database/mysql/migration');

for (const province of ['bc', 'on']) {
  test(`Flyway common + ${province} migrations have unique normalized versions`, () => {
    const versions = new Map();
    const migrations = readMigrations();
    assert.ok(migrations['common/V1_0_59_72__Convert_phone_numbers.java']);
    for (const name of Object.keys(migrations)) {
      if (!['common', province].includes(name.split('/')[0])) continue;
      const version = versionOf(name).join('.');
      assert.equal(versions.has(version), false,
        `duplicate Flyway version ${version}: ${versions.get(version)} and ${name}`);
      versions.set(version, name);
    }
    assert.ok(versions.size > 10, 'must inspect the full combined migration set');
  });
}

// The demo reload reapplies data migrations after schema creation. A renamed file
// must fail this contract before a fresh database is left partially initialized.
test('devcontainer demo reapply paths name existing migrations', () => {
  const script = fs.readFileSync(path.join(__dirname, '../.devcontainer/db/scripts/populate_db.sh'), 'utf8');
  const paths = [...script.matchAll(/"\$\{MIG\}\/([^"\n]+\.sql)"/g)].map(match => match[1]);
  assert.ok(paths.length >= 4, 'must inspect the demo reapply migrations');
  for (const migration of paths) assert.ok(fs.existsSync(path.join(root, migration)), migration);
});
