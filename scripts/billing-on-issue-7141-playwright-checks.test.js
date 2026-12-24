// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 CARLOS Contributors
/** @since 2026-12-10 */
'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const { execFileSync } = require('node:child_process');
const os = require('node:os');
const path = require('node:path');
const { createRecorder, createSqlRunner, assertStrictPage } = require('./lib/playwright-harness');
const { stepRunner } = require('./lib/billing-on-step-runner');
const { retainFixtures } = require('./lib/uncertain-server-writes');
const { cleanupBatch, assertReleased, restoreGst, rejectionRows, diskOutputs, retireDiskOutputs, firstBatchNames, filenameReservations } = require('./billing-on-issue-7141-playwright-checks');

test('partial batch cleanup preserves default-demographic and conflicting provider records', t => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-7141-batch-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const python = [
    'import json, sqlite3, sys',
    'db = sqlite3.connect(sys.argv[1])',
    'with db:',
    '    for query, params in json.load(sys.stdin): rows = db.execute(query, params).fetchall()',
    'print(json.dumps(rows))',
  ].join('\n');
  const execute = statements => JSON.parse(execFileSync('python3', ['-c', python, path.join(dir, 'fixture.sqlite')],
    { input: JSON.stringify(statements), encoding: 'utf8' }));
  const sql = {
    rows(query, params = []) { return execute([[query, params]]).map(row => row.map(String)); },
    value(query, params) { return this.rows(query, params)[0][0]; },
    transaction(statements) { execute(statements.map(({ query, parameters }) => [query, parameters])); },
  };
  const tables = {
    provider: 'provider_no, last_name, first_name', providersite: 'provider_no,site_id',
    demographic: 'demographic_no,last_name', demographicArchive: 'demographic_no,last_name',
    billing_on_cheader1: "id,demographic_no DEFAULT '0',provider_no",
    billing_on_item: 'ch1_id', billing_on_transaction: 'ch1_id', billing_on_ext: 'billing_no',
    batch_billing: 'demographic_no,billing_provider_no',
  };
  execute(Object.entries(tables).map(([table, columns]) => [`CREATE TABLE ${table}(${columns})`, []]));
  function insert(table, rows) {
    execute(rows.map(row => [`INSERT INTO ${table} VALUES (${row.map(() => '?').join(',')})`, row]));
  }
  const snapshot = () => Object.keys(tables).map(table => sql.rows(`SELECT * FROM ${table}`));
  const foreign = '812345';
  const fixture = { providerNo: foreign, demos: [], marker: 'FAKE-PWab', tag: 'A12' };
  insert('provider', [[foreign, 'another owner', 'other']]);
  insert('providersite', [[foreign, '7']]);
  execute([["INSERT INTO billing_on_cheader1 (id,provider_no) VALUES ('77',?)", [foreign]]]);
  for (const table of ['billing_on_item', 'billing_on_transaction', 'billing_on_ext']) insert(table, [['77']]);
  insert('batch_billing', [['0', foreign]]);
  const before = snapshot();
  cleanupBatch(sql, fixture);
  assert.deepEqual(snapshot(), before);

  const provider = '865432';
  insert('provider', [[provider, fixture.marker, 'Batch A12']]);
  insert('providersite', [[provider, '7']]);
  insert('demographic', [['20', 'FAKE-PWab-A12a']]);
  insert('demographicArchive', [['21', 'FAKE-PWab-A12b']]);
  insert('billing_on_cheader1', [['93', '20', provider]]);
  for (const table of ['billing_on_item', 'billing_on_transaction', 'billing_on_ext']) insert(table, [['93']]);
  insert('batch_billing', [['20', provider], ['21', provider]]);
  cleanupBatch(sql, { ...fixture, providerNo: provider, demos: ['20', '21'] });
  assert.deepEqual(snapshot(), before);
});

test('disk release rejects any one retained disk, filename or batch header', () => {
  for (const table of ['disks', 'filenames', 'headers']) {
    const rows = { disks: [], filenames: [], headers: [] };
    rows[table].push(['42']);
    assert.throws(() => assertReleased(rows), /rejected claim file kept/);
  }
  assert.doesNotThrow(() => assertReleased({ disks: [], filenames: [], headers: [] }));
});

test('each disk table can establish ownership with its own fixture keys', () => {
  const queries = [];
  const fixture = { providerNo: '970001', ohipNo: '960001', groupNo: '8012' };
  const rows = rejectionRows({ rows(query, parameters) { queries.push([query, parameters]); return []; } }, fixture);
  assertReleased(rows);
  assert.deepEqual(queries.map(([, args]) => args), [['8012'], ['970001', '960001'], ['8012', '960001']]);
  for (const [query] of queries) assert.doesNotMatch(query, /join|exists/i);
});

test('disk POST requires exactly one correlated completed HTTP 200 after the click starts', async () => {
  const { EventEmitter } = require('node:events');
  const { observeDiskPost } = require('./billing-on-group-disk-zero-total-playwright-checks');
  const { drainWrites, hasUncertainWrites } = require('./lib/uncertain-server-writes');
  for (const outcome of ['preflight', 'wait failed after click', 'response lost', 'body lost', 'mismatched response',
    'early duplicate', 'late duplicate', 403, 500, 502, 503, 504, 'confirmed']) {
    const context = {};
    const page = new EventEmitter();
    const request = { method: () => 'POST', url: () => 'https://fixture.invalid/carlos/billing/CA/ON/ViewOngenreport' };
    const operation = observeDiskPost(context, page, async startClick => {
      if (outcome === 'preflight') throw Error('pre-click check failed');
      startClick();
      if (outcome === 'wait failed after click') throw Error('no request event observed');
      page.emit('request', request);
      if (outcome === 'early duplicate') page.emit('request', { ...request });
      if (outcome === 'response lost') throw Error('no response');
      return [{ request: () => outcome === 'mismatched response' ? { ...request } : request,
        status: () => typeof outcome === 'number' ? outcome : 200,
        finished: async () => outcome === 'body lost' ? Error('incomplete response') : null }];
    });
    if (['confirmed', 'late duplicate'].includes(outcome)) await operation;
    else await assert.rejects(operation, outcome === 'preflight' ? /pre-click/ : /outcome is unknown/);
    if (outcome === 'late duplicate') page.emit('request', { ...request });
    page.emit('close');
    await drainWrites(context);
    assert.equal(hasUncertainWrites(context), !['confirmed', 'preflight'].includes(outcome), String(outcome));
    assert.equal(page.listenerCount('request'), 0);
  }
});

test('first-batch preflight catches external reservations for either generated filename', () => {
  const names = firstBatchNames({ groupNo: '8123', ohipNo: '960123' });
  assert.equal(new Set(names).size, 24);
  assert.deepEqual(names.slice(-2), ['HL8123.001', 'HL8123_960123_001.html']);
  const probe = [
    'import sqlite3, sys, json',
    'db = sqlite3.connect(":memory:")',
    'query, args = json.load(sys.stdin)',
    'tables = {"billing_on_diskname": ["ohipfilename"], "billing_on_filename": ["htmlfilename"],',
    '          "billactivity": ["ohipfilename","htmlfilename"], "billing_filename_import": ["original_filename","imported_filename"]}',
    'for table, cols in tables.items(): db.execute("CREATE TABLE " + table + "(" + ",".join(cols) + ")")',
    'assert db.execute(query, args).fetchone()[0] == 0',
    'for table, cols in tables.items():',
    '    for col in cols:',
    '        for filename in ["HL8123.001","HL8123_960123_001.html"]:',
    '            db.execute("INSERT INTO " + table + "(" + col + ") VALUES (?)", [filename])',
    '            assert db.execute(query, args).fetchone()[0] == 1',
    '            db.execute("DELETE FROM " + table)',
    'print(db.execute(query, args).fetchone()[0])',
  ].join('\n');
  assert.equal(filenameReservations({ value(query, args) {
    return execFileSync('python3', ['-c', probe], { input: JSON.stringify([query, args]), encoding: 'utf8' }).trim();
  } }, names), '0');
});

test('disk preflight recognises occupied base names, companions and backups without touching contents', t => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-7141-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const expected = ['HL8123.001', 'HA8123_960123_002.html', 'HL8123.001.2', '.ohip-preview-HL8123.001-12.bak',
    '.ohip-write-HL8123.001-134230.tmp', '.ohip-rollback-HA8123_960123_002.html-3242.tmp'];
  const unrelated = ['HL8124.001', 'HA8123_960999_002.html', 'HL8123.001x2', 'HL8123.001\n', 'HL8123.001-12.tmp',
    '.ohip-write-HL8124.001-14.tmp', '.ohip-rollback-HA8123_960999_002.html-42.tmp',
    '.ohip-preview-HL8123.001-12.tmp', '.ohip-write-HL8123.001-12.bak', '.ohip-preview-HL8123.001.2-12.bak'];
  for (const entry of [...expected, ...unrelated]) fs.writeFileSync(path.join(dir, entry), 'before');
  assert.deepEqual(diskOutputs(dir, { groupNo: '8123', ohipNo: '960123' }).sort(), expected.sort());
  for (const entry of [...expected, ...unrelated]) assert.equal(fs.readFileSync(path.join(dir, entry), 'utf8'), 'before');
});

test('disk cleanup leaves unidentified partial write and rollback files in place with a visible failure', t => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-7141-partial-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const fixture = { groupNo: '8123', ohipNo: '960123' };
  for (const prefix of ['write', 'rollback']) {
    const partial = path.join(dir, `.ohip-${prefix}-HL8123.001-1234.tmp`);
    fs.writeFileSync(partial, 'incomplete');
    assert.throws(() => retireDiskOutputs(dir, fixture, 'FAKE-PWab'), /retain it for recovery/);
    assert.equal(fs.readFileSync(partial, 'utf8'), 'incomplete');
    fs.unlinkSync(partial);
  }
});

test('GST restore recreates missing baseline rows and leaves an identical snapshot alone', () => {
  const original = [['4', '1', '13']];
  for (const start of [[], [['5', '0', '5']], original]) {
    let rows = start;
    let transactions = 0;
    restoreGst({
      rows() { return rows; },
      transaction(statements) {
        assert.equal(statements[0].query, 'DELETE FROM gstControl');
        assert.deepEqual(statements[1].parameters, original[0]);
        rows = [statements[1].parameters];
        transactions++;
      },
    }, original);
    assert.deepEqual(rows, original);
    assert.equal(transactions, start === original ? 0 : 1);
  }
});

test('one failed browser step preserves bounded evidence and a clean next step can pass', async () => {
  const recorder = createRecorder();
  const lines = [];
  const steps = stepRunner({ recorder, context: { pages: () => [] }, async step(label, body) { await body(); assertStrictPage(recorder); } },
    { name: 'billing-on-issue-7141', stepCount: 2, log: line => lines.push(line) });
  await steps.run('7141-A4 example', () => {
    recorder.consoleIssues.push({ type: 'error', text: 'SENTINEL_PATIENT' });
    recorder.badResponses.push({ status: 502, url: 'https://invalid.example/?name=SENTINEL_PATIENT' });
    throw new Error('SENTINEL_PATIENT');
  });
  await steps.run('7141-A5 next', () => {});
  assert.throws(() => steps.finish(), /1 of 2 steps failed: 7141-A4/);
  assert.equal(recorder.consoleIssues.length, 1);
  assert.equal(recorder.badResponses[0].status, 502);
  assert.match(recorder.consoleIssues[0].label, /7141-A4/);
  assert.doesNotMatch(JSON.stringify([recorder, lines]), /SENTINEL_PATIENT/);
});

test('a billing check cannot pass with missing or unacknowledged steps', async () => {
  const context = { pages: () => [] };
  const recorder = createRecorder();
  const session = { context, recorder, async step(label, body) { await body(); } };
  const details = { name: 'billing-on-issue-7141', stepCount: 2 };
  const incomplete = stepRunner(session, details);
  await incomplete.run('7141-A5 one step', () => {});
  assert.throws(() => incomplete.finish(), /Executed 1 of 2 named steps/);

  const uncertain = stepRunner(session, details);
  await assert.rejects(uncertain.run('7141-A5 unacknowledged', () => {
    retainFixtures(context);
    throw new Error('Untrusted HTTP response');
  }), /POST outcome is unknown/);
});

test('bound fixture transaction uses one client, preserves placeholder values and commits last', () => {
  const calls = [];
  const runner = createSqlRunner({ host: 'localhost', password: 'fake' }, {
    exec(_command, _args, options) { calls.push(options.input); return ''; },
  });
  try {
    runner.transaction([{ query: 'INSERT INTO t VALUES (?, ?, ?, ?)', parameters: ["x'\\", '', null, 0] },
      { query: 'DELETE FROM t WHERE id=?', parameters: [2] }]);
    assert.equal(calls.length, 1);
    assert.match(calls[0], /^START TRANSACTION;/);
    assert.equal(calls[0].match(/EXECUTE carlos_pw_statement USING/g).length, 2);
    assert.doesNotMatch(calls[0], /INSERT INTO t|x'/);
    assert.match(calls[0], /CONVERT\(X'78275c'/);
    assert.match(calls[0], /; COMMIT;\n$/);
  } finally { runner.dispose(); }
});
