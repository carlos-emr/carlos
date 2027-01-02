/* Copyright (c) 2027 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const { execFileSync, spawnSync } = require('node:child_process');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const test = require('node:test');

function fixture(t) {
  const cwd = fs.mkdtempSync(path.join(os.tmpdir(), 'flyway-release-'));
  t.after(() => fs.rmSync(cwd, { recursive: true, force: true }));
  function write(file, data) {
    const target = path.join(cwd, file);
    fs.mkdirSync(path.dirname(target), { recursive: true });
    fs.writeFileSync(target, data);
  }
  for (const file of ['flyway-record-release.js', 'lib/flyway-ledger.js']) {
    write('scripts/' + file, fs.readFileSync(path.join(__dirname, file)));
  }
  const file = 'scripts/flyway-released-migrations.txt';
  write(file, 'floor 2026.08 1.0.60\n');
  // Run both the fixture and the recorder against the temporary repo, even inside a Git hook.
  const env = Object.fromEntries(Object.entries(process.env).filter(([key]) => !key.startsWith('GIT_')));
  env.GIT_CONFIG_GLOBAL = os.devNull;
  env.GIT_CONFIG_NOSYSTEM = '1';
  const git = (...args) => execFileSync('git', ['-c', 'user.name=Test', '-c', 'user.email=test@example.org',
    '-c', 'commit.gpgSign=false', '-c', 'tag.gpgSign=false', ...args], { cwd, env });
  git('init', '-q');
  function tag(name) {
    git('add', '.');
    git('commit', '-qm', name);
    git('tag', '-a', name, '-m', name);
  }
  function run(expected, ...args) {
    const result = spawnSync(process.execPath, ['scripts/flyway-record-release.js', ...args], { cwd, env, encoding: 'utf8' });
    if (result.error) throw result.error;
    assert.equal(result.status, expected, result.stdout + result.stderr);
    return result.stdout + result.stderr;
  }
  return { write, tag, run, git, ledger: () => fs.readFileSync(path.join(cwd, file), 'utf8') };
}

test('checks tagged SQL and Java against earlier pins, independently of the working tree', t => {
  const { write, tag, run, ledger } = fixture(t);
  const sql = 'database/mysql/migration/on/V1.0.1__example.sql';
  write(sql, 'SELECT 1;\n');
  tag('first');
  run(0, 'first');
  const first = ledger();
  write('src/main/java/db/migration/common/V1_0_2__Example.java', 'class Example {}\n');
  tag('second');
  write(sql, 'SELECT 2;\n');
  assert.match(run(1, '--check', 'second'), /common\/V1_0_2__Example.java is missing/);
  assert.equal(ledger(), first);
  run(0, 'second');
  const both = ledger();
  assert.match(run(0, '--check', 'second'), /2 migration\(s\) verified/);
  run(0, '--check', 'first');
  run(0, 'second');
  assert.equal(ledger(), both);
  tag('changed');
  assert.match(run(1, '--check', 'changed'), /on\/V1.0.1__example.sql differs/);
  assert.equal(ledger(), both);
});

test('refuses empty tags and malformed checks without recording anything', t => {
  const { tag, run, ledger } = fixture(t);
  const before = ledger();
  tag('empty');
  assert.match(run(1, '--check', 'empty'), /no Flyway migrations/);
  assert.match(run(1, '--check'), /usage/);
  assert.match(run(1, 'empty', '--check'), /usage/);
  assert.equal(ledger(), before);
});

test('rejects migration paths that cannot be recorded in a whitespace-delimited ledger', t => {
  const { write, tag, run, ledger } = fixture(t);
  const before = ledger();
  write('database/mysql/migration/bc/V1__example.sql', 'SELECT 1;\n');
  write('database/mysql/migration/bc/V2__with space.sql', 'SELECT 2;\n');
  tag('space');
  assert.match(run(1, '--check', 'space'), /Cannot represent migration path/);
  assert.match(run(1, 'space'), /Cannot represent migration path/);
  assert.equal(ledger(), before);
});

test('refuses tags outside the current history and names that are only branches', t => {
  const { write, tag, run, git, ledger } = fixture(t);
  tag('base');
  write('database/mysql/migration/common/V1__baseline.sql', 'SELECT 1;\n');
  tag('future');
  git('checkout', '-q', '--detach', 'base');
  git('branch', 'branch-only');
  const before = ledger();
  assert.match(run(1, '--check', 'future'), /not in this branch's history/);
  run(1, '--check', 'branch-only');
  assert.equal(ledger(), before);
});

test('a matching last entry cannot hide a conflicting checksum', t => {
  const { write, tag, run, ledger } = fixture(t);
  write('database/mysql/migration/common/V1__baseline.sql', 'SELECT 1;\n');
  tag('initial');
  run(0, 'initial');
  const conflict = `earlier common/V1__baseline.sql ${'0'.repeat(64)}\n` + ledger();
  write('scripts/flyway-released-migrations.txt', conflict);
  assert.match(run(1, '--check', 'initial'), /conflicting checksums/);
  assert.equal(ledger(), conflict);
});
