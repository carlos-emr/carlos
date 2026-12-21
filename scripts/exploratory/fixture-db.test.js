// Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
'use strict';
const assert = require('node:assert/strict');
const { test } = require('node:test');
const { spawn } = require('node:child_process');
const { bulk, withFixtureLock } = require('./fixture-db');
const { boundStatement } = require('../lib/playwright-harness');

test('repeat placeholders without inserting the data into SQL', () => {
  const text = "O'Connor, café ?";
  const { query, parameters } = bulk('INSERT INTO demo(id,name,created)', '(?,?,NOW())', [[1, text], [2, null]]);
  assert.equal(query, 'INSERT INTO demo(id,name,created) VALUES (?,?,NOW()),(?,?,NOW())');
  assert.deepEqual(parameters, [1, text, 2, null]);
  assert.ok(!boundStatement(query, parameters).includes(text));
  assert.throws(() => bulk('INSERT INTO demo(id,name)', '(?,?)', [[1]]), /width/);
});

test('fixed-range seeds preflight first and bind every batch in one transaction', () => {
  for (const fixture of ['long-history', 'recall', 'recall-controls']) {
    const { setup } = require('./scale/' + fixture);
    const batches = [];
    const sql = { value: () => '0', transaction: (statements) => batches.push(statements) };
    setup({ sql });
    assert.equal(batches.length, 1);
    assert.ok(batches[0].length > 1);
    for (const { query, parameters } of batches[0]) {
      assert.equal(query.split('?').length - 1, parameters.length);
      assert.ok(parameters.length < 65536);
    }
    sql.value = () => '1';
    assert.throws(() => setup({ sql }), assert.AssertionError);
    assert.equal(batches.length, 1);
  }
});

function session(reply) {
  let client;
  return {
    openSession() {
      client = spawn(process.execPath, ['-e', `
        process.stdin.once('data', input => {
          if (!String(input).includes('GET_LOCK(')) process.exit(1);
          console.log(process.argv[1]);
        });
        process.stdin.resume();
      `, reply]);
      return client;
    },
    closed: () => client.exitCode !== null,
  };
}

test('a competing or unavailable fixture lock prevents the preflight and all writes', async () => {
  for (const reply of ['0', 'NULL']) {
    const sql = session(reply);
    await assert.rejects(withFixtureLock(sql, () => assert.fail('fixture ran')), /Another replay/);
    assert.ok(sql.closed());
  }
});

test('hold the session through cleanup and release on failure', async () => {
  const sql = session('1');
  await assert.rejects(withFixtureLock(sql, async () => {
    try {
      throw Error('fixture failure');
    } finally {
      await new Promise(resolve => setImmediate(resolve));
      assert.ok(!sql.closed());
    }
  }), /fixture failure/);
  assert.ok(sql.closed());
});
