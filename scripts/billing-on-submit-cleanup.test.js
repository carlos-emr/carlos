/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { execFileSync } = require('node:child_process');
const { cleanupAppointmentArchives, FIXTURE_LABELS } = require('./lib/billing-on-submit-cleanup');
const { seedAppointment } = require('./lib/gap-billing-support');
const fixture = { stamp: 'PW_BILL_12345', providerNo: '999998', demographicNo: '1', billingDate: '2024-05-06', labels: ['ohip', 'wsib', 'bonus'], appointmentIds: ['16', '17', '18'] };
const row = (id, appointment, label = 'ohip', provider = '999998') => [String(id), String(appointment), provider, '1', '2024-05-06', `PW_BILL_12345 ${label}`, `PW_BILL_12345 ${label}`];

function database({ live = [], archived = [], failDelete = false, ignoreDelete = false } = {}) {
  const deleted = [];
  return {
    deleted,
    rows(query) {
      if (query.includes('FROM appointmentArchive')) {
        if (query.startsWith('SELECT id,appointment_no')) return archived;
        return archived.map(r => [r[0]]);
      }
      assert.match(query, /FROM appointment WHERE/);
      return live;
    },
    execute(query) {
      assert.match(query, /^DELETE FROM appointmentArchive WHERE id IN \(/);
      assert.match(query, /provider_no='999998' AND demographic_no=1 AND appointment_date='2024-05-06'/);
      assert.match(query, /notes IN \('PW_BILL_12345 ohip','PW_BILL_12345 wsib','PW_BILL_12345 bonus'\) AND reason=notes/);
      assert.doesNotMatch(query, /LIKE|id\s*>/);
      if (failDelete) throw new Error('archive delete failed');
      deleted.push(query);
      if (!ignoreDelete) archived = [];
    },
  };
}

test('real SQL deletes owned archives and preserves a similarly marked foreign archive', t => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'billing-submit-cleanup-'));
  t.after(() => fs.rmSync(root, { recursive: true, force: true }));
  const file = path.join(root, 'fixture.sqlite');
  const query = statement => JSON.parse(execFileSync('python3', ['-c',
    'import json,sqlite3,sys; db=sqlite3.connect(sys.argv[1]); rows=db.execute(sys.argv[2]).fetchall(); db.commit(); print(json.dumps(rows))',
    file, statement], { encoding: 'utf8', timeout: 10000 }));
  query('CREATE TABLE appointment (appointment_no INTEGER,provider_no TEXT,demographic_no INTEGER,appointment_date TEXT,notes TEXT,reason TEXT)');
  query('CREATE TABLE appointmentArchive (id INTEGER,appointment_no INTEGER,provider_no TEXT,demographic_no INTEGER,appointment_date TEXT,notes TEXT,reason TEXT)');
  for (const [appointment,label] of [[16,'ohip'],[17,'wsib'],[18,'bonus']]) {
    const values = `${appointment},'999998',1,'2024-05-06','PW_BILL_12345 ${label}','PW_BILL_12345 ${label}'`;
    query(`INSERT INTO appointment VALUES (${values})`);
    query(`INSERT INTO appointmentArchive VALUES (${appointment + 185},${values})`);
  }
  query("INSERT INTO appointmentArchive VALUES (9999,999,'777777',2,'2024-05-06','PW_BILL_123456 ohip','PW_BILL_123456 ohip')");
  assert.deepEqual(cleanupAppointmentArchives(query, query, fixture), ['16','17','18']);
  assert.deepEqual(query('SELECT id,provider_no,demographic_no,notes FROM appointmentArchive'),
    [[9999,'777777',2,'PW_BILL_123456 ohip']]);
});

test('refuses a foreign version of a captured appointment before deleting any row', () => {
  const db = database({ live: [row(16,16)], archived: [row(201,16), row(9999,17,'wsib','777777')] });
  assert.throws(() => cleanupAppointmentArchives(db.rows, db.execute, fixture), /Unowned/);
  assert.equal(db.deleted.length, 0);
});

test('refuses a changed appointment identity before even considering its archive', () => {
  const db = database({ live: [row(16,16,'ohip','777777')], archived: [row(201,16)] });
  assert.throws(() => cleanupAppointmentArchives(db.rows, db.execute, fixture), /Unowned/);
  assert.equal(db.deleted.length, 0);
});

test('recovers an inserted appointment whose ID lookup was lost using exact run notes and owner fields', () => {
  const db = database({ live: [row(16,16)], archived: [row(201,16)] });
  assert.deepEqual(cleanupAppointmentArchives(db.rows, db.execute, { ...fixture, appointmentIds: [] }), ['16']);
  assert.equal(db.deleted.length, 1);
});

test('propagates partial cleanup failures and refuses to claim success when DELETE leaves rows', () => {
  for (const mode of ['failDelete','ignoreDelete']) {
    const db = database({ archived: [row(201,16)], [mode]: true });
    assert.throws(() => cleanupAppointmentArchives(db.rows, db.execute, fixture), /archive delete failed|archives remain/);
  }
});

test('every appointment label the check books is one its cleanup accepts', () => {
  const check = fs.readFileSync(path.join(__dirname, 'billing-on-submit-playwright-checks.js'), 'utf8');
  const booked = [...check.matchAll(/\blabel: '([^']+)'/g)].map(match => match[1]);
  assert.ok(booked.length >= 5, 'the check no longer books its labelled appointments the way this test reads them');
  // A label the cleanup refuses stops it before its first delete, leaving every fixture row behind.
  assert.deepEqual(booked.filter(label => !FIXTURE_LABELS.includes(label)), []);
});

test('an unknown fixture label is refused before any database action', () => {
  const forbidden = () => { throw new Error('unexpected database action'); };
  assert.throws(() => cleanupAppointmentArchives(forbidden, forbidden, { ...fixture, labels: ['other'] }),
    /Unexpected billing fixture label/);
});

test('an interrupted setup before any appointment attempt performs no database action', () => {
  const forbidden = () => { throw new Error('unexpected database action'); };
  assert.deepEqual(cleanupAppointmentArchives(forbidden, forbidden, { ...fixture, labels: [], appointmentIds: [] }), []);
});

function gapAppointments(t) {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'gap-billing-appointment-cleanup-'));
  t.after(() => fs.rmSync(root, { recursive: true, force: true }));
  const file = path.join(root, 'fixture.sqlite');
  // SQLite executes the predicates and transactions. Substitute MariaDB's binary syntax and fixed clock.
  const localSql = query => query.replace(/BINARY (\w+)=BINARY \?/g, '$1 COLLATE BINARY=?')
    .replaceAll('CURDATE()', "'2026-12-11'").replaceAll('NOW()', 'CURRENT_TIMESTAMP');
  const run = statements => JSON.parse(execFileSync('python3', ['-c', `
import json, sqlite3, sys
db = sqlite3.connect(sys.argv[1])
result = None
with db:
    for query, parameters in json.loads(sys.argv[2]):
        cursor = db.execute(query, parameters)
        result = cursor.fetchall() if cursor.description else cursor.lastrowid
print(json.dumps(result))
`, file, JSON.stringify(statements.map(([query, parameters]) => [localSql(query), parameters]))], { encoding: 'utf8', timeout: 10000 }));
  const query = (statement, parameters = []) => run([[statement, parameters]]);
  query(`CREATE TABLE appointment (appointment_no INTEGER PRIMARY KEY, provider_no TEXT, appointment_date TEXT,
    start_time TEXT, end_time TEXT, name TEXT, demographic_no INTEGER, program_id INTEGER, notes TEXT, reason TEXT,
    location TEXT, resources TEXT, type TEXT, style TEXT, billing TEXT, status TEXT, createdatetime TEXT,
    updatedatetime TEXT, creator TEXT, remarks TEXT, urgency TEXT)`);
  query('CREATE TABLE appointmentArchive AS SELECT * FROM appointment WHERE 0');
  const cleanup = [];
  let connected = false;
  const insertId = (statement, parameters) => String(query(statement, parameters));
  const sql = {
    insertId,
    rows: (statement, parameters) => query(statement, parameters).map(columns => columns.map(String)),
    value(statement, parameters) {
      if (statement.startsWith('SELECT ADDTIME')) return '14:29:00';
      if (statement.endsWith('SELECT LAST_INSERT_ID()')) return insertId(statement.split(';')[0], parameters);
      return String(query(statement, parameters)[0]?.[0] ?? '');
    },
    execute: query,
    transaction: statements => run(statements.map(({ query: statement, parameters }) => [statement, parameters])),
  };
  const session = {
    sql, patient: '3059', marker: 'FAKE-PW0123456789abcdef', provider: '999998',
    context: { browser: () => ({ isConnected: () => connected }) },
    cleanup: callback => cleanup.push(callback),
  };
  const archive = id => query('INSERT INTO appointmentArchive SELECT * FROM appointment WHERE appointment_no=?', [id]);
  return { query, session, archive, cleanup, connect: () => { connected = true; } };
}

test('gap billing cleanup retires every version of the owned appointment and preserves the unrelated one', t => {
  const { query, session, archive, cleanup } = gapAppointments(t);
  const id = seedAppointment(session);
  archive(id);
  archive(id);
  query('UPDATE appointment SET status=? WHERE appointment_no=?', ['B', id]);
  query('INSERT INTO appointment (appointment_no, demographic_no, name) VALUES (99, 4000, ?)', [`${session.marker},Workflow`]);
  archive('99');
  cleanup[0]();
  assert.deepEqual(query('SELECT appointment_no FROM appointmentArchive ORDER BY appointment_no'), [[99]]);
  assert.deepEqual(query('SELECT appointment_no FROM appointment'), [[99]]);
});

test('gap billing cleanup refuses a mismatched archive before deleting its exact live appointment', t => {
  const { query, session, archive, cleanup } = gapAppointments(t);
  const id = seedAppointment(session);
  archive(id);
  query('UPDATE appointmentArchive SET provider_no=? WHERE appointment_no=?', ['123456', id]);
  assert.throws(cleanup[0], /Unowned appointment version/);
  assert.deepEqual(query('SELECT appointment_no FROM appointment'), [[Number(id)]]);
  assert.deepEqual(query('SELECT provider_no FROM appointmentArchive'), [['123456']]);
});

test('gap billing cleanup separates identical slots and recovers one appointment with a lost generated id', t => {
  const { query, session, archive, cleanup } = gapAppointments(t);
  const first = seedAppointment(session);
  archive(first);
  const insert = session.sql.insertId;
  session.sql.insertId = (statement, parameters) => { insert(statement, parameters); throw new Error('lost generated key'); };
  assert.throws(() => seedAppointment(session), /lost generated key/);
  const live = query('SELECT appointment_no, name, reason, start_time, remarks FROM appointment ORDER BY appointment_no');
  assert.equal(live.length, 2);
  assert.deepEqual(live[0].slice(1, 4), live[1].slice(1, 4));
  assert.notEqual(live[0][4], live[1][4]);
  archive(String(live[1][0]));

  cleanup[1]();
  assert.deepEqual(query('SELECT appointment_no FROM appointment'), [[Number(first)]]);
  assert.deepEqual(query('SELECT appointment_no FROM appointmentArchive'), [[Number(first)]]);
  cleanup[0]();
  assert.deepEqual(query('SELECT COUNT(*) FROM appointment'), [[0]]);
  assert.deepEqual(query('SELECT COUNT(*) FROM appointmentArchive'), [[0]]);
});

test('gap billing cleanup keeps owned appointment data when the browser close is unconfirmed', t => {
  const { query, session, archive, cleanup, connect } = gapAppointments(t);
  const id = seedAppointment(session);
  archive(id);
  connect();
  assert.throws(cleanup[0], /browser close is unconfirmed/);
  assert.deepEqual(query('SELECT appointment_no FROM appointment'), [[Number(id)]]);
  assert.deepEqual(query('SELECT appointment_no FROM appointmentArchive'), [[Number(id)]]);
});
