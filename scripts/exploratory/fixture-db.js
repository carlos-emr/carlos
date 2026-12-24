// Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
'use strict';
const assert = require('node:assert/strict');
const { execFileSync, spawn } = require('node:child_process');
const { once } = require('node:events');
const { createInterface } = require('node:readline');
const { boundStatement } = require('../lib/playwright-harness');

// Only placeholder groups repeat. Each row's values are bound separately.
function bulk(query, group, rows) {
  assert.ok(rows.length, 'Expected at least one fixture row');
  const width = group.split('?').length - 1;
  assert.ok(width && rows.every((row) => row.length === width), 'Invalid fixture row width');
  return { query: query + ' VALUES ' + rows.map(() => group).join(','), parameters: rows.flat() };
}

function dockerDb(schema) {
  const clients = {
    carlos: ['b11db', 'sh', '-c', 'MYSQL_PWD="$MARIADB_ROOT_PASSWORD" exec mariadb -uroot "$@"', 'mariadb'],
    oscar: ['pay19db', 'mysql'],
    oscarpaired: ['pay19db', 'mysql'],
    oscarfollow: ['pay19db', 'mysql'],
    oscarround: ['round19db', 'mysql', '--defaults-extra-file=/opt/demo/client.cnf'],
  };
  assert.ok(Object.hasOwn(clients, schema));
  const args = ['exec', '-i', ...clients[schema], '--default-character-set=utf8mb4', '-NB',
    '--skip-force', '--skip-reconnect', schema];
  function batch(statement) {
    let output;
    try {
      output = execFileSync('docker', args, {
        input: statement + ';\n', encoding: 'utf8', timeout: 30000, killSignal: 'SIGKILL',
        maxBuffer: 24 * 1024 * 1024, stdio: ['pipe', 'pipe', 'pipe'],
      }).replace(/\n$/, '');
    } catch (e) {
      throw Error(e.code === 'ETIMEDOUT' ? 'Demo query timed out after 30s' : 'Demo query failed (' + e.status + ')');
    }
    return output ? output.split('\n').map((row) => row.split('\t')) : [];
  }
  const rows = (query, parameters = []) => batch(boundStatement(query, parameters));
  return Object.assign(rows, {
    rows, execute: rows, value: (...args) => rows(...args)[0]?.[0],
    insertId: (query, parameters) => batch(boundStatement(query, parameters) + '; SELECT LAST_INSERT_ID()')[0][0],
    transaction(statements) {
      // Batch mode stops on error. Closing the session rolls back uncommitted InnoDB writes.
      const commands = statements.map(({ query, parameters = [] }) => boundStatement(query, parameters));
      batch(['START TRANSACTION', ...commands, 'COMMIT'].join('; '));
    },
    openSession: () => spawn('docker', [...args, '--unbuffered']),
    dispose() {},
  });
}

// GET_LOCK is connection-scoped. Keep the client open across the preflight,
// browser work and cleanup, even though individual queries use fresh sessions.
async function withFixtureLock(sql, work) {
  const client = sql.openSession();
  const lines = createInterface({ input: client.stdout });
  client.stderr.resume();
  const closed = once(client, 'close');
  let active = false;
  client.once('close', () => {
    if (active) {
      console.error('Lost the fixture lock. Stop and restore the disposable demo before retrying.');
      process.exit(2);
    }
  });
  const timeout = setTimeout(() => client.kill('SIGKILL'), 30000);
  try {
    const ready = Promise.race([
      once(lines, 'line').then(([line]) => line),
      closed.then(() => { throw Error('Could not open the fixture lock session'); }),
      once(client.stdin, 'error').then(() => { throw Error('Could not send the fixture lock request'); }),
    ]);
    client.stdin.write("SELECT GET_LOCK(CONCAT('carlos.qa7277.',DATABASE()),0);\n");
    assert.equal(await ready, '1', 'Another replay owns this demo database');
    clearTimeout(timeout);
    active = true;
    return await work();
  } finally {
    active = false;
    clearTimeout(timeout);
    const stop = setTimeout(() => client.kill('SIGKILL'), 5000);
    client.stdin.end();
    try {
      await closed;
    } finally {
      clearTimeout(stop);
      lines.close();
    }
  }
}

module.exports = { bulk, dockerDb, withFixtureLock };
