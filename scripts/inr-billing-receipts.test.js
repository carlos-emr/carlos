/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { trackInrBillingReceipts, registerInrCleanup, INR_SOURCE_WITHOUT_RECEIPTS } = require('./lib/inr-billing-receipts');
let DatabaseSync;
try {
  ({ DatabaseSync } = require('node:sqlite'));
} catch (error) {
  if (error.code !== 'ERR_UNKNOWN_BUILTIN_MODULE') throw error;
}

const type = 'ON_INR_BILLED_DATE_V1', marker = 'FAKE-PW0123456789abcdef';
const fresh = 'billinginr/7/2027-01-09', carried = 'billinginr/7/2026-12-08';
const corrected = 'billinginr/7/2027-01-10';
const firstUuid = 'c731f03d-3d53-4c93-aa48-01234567890a', secondUuid = 'cf5b105e-4d54-4d65-a233-02468ace1357';

function fixture(t) {
  const db = new DatabaseSync(':memory:');
  t.after(() => db.close());
  db.function('CONCAT', { varargs: true }, (...parts) => parts.join(''));
  db.exec(`CREATE TABLE demographic(demographic_no INTEGER PRIMARY KEY,last_name TEXT);
    CREATE TABLE billinginr(billinginr_no INTEGER PRIMARY KEY,demographic_no INTEGER,demographic_name TEXT,provider_no TEXT,status TEXT,createdatetime TEXT);
    CREATE TABLE ResourceStorage(id INTEGER PRIMARY KEY,uuid TEXT,resourceType TEXT,resourceName TEXT,fileContents BLOB,uploadDate TEXT,reference_date TEXT,active INTEGER DEFAULT 0);`);
  db.prepare('INSERT INTO demographic VALUES(42,?)').run(marker);
  db.prepare("INSERT INTO billinginr VALUES(7,42,?,'123','A','2026-12-08')").run(marker + '-A8');
  const state = { connected: false, beforeTransaction() {} };
  // SQLite takes its write lock at BEGIN IMMEDIATE. Emulate the single MariaDB
  // session variable while executing the observation and guarded DELETE as SQL.
  const local = query => query.replaceAll(/BINARY (\w+)=BINARY \?/g, '$1 COLLATE BINARY=?')
    .replace("DATE_FORMAT(createdatetime,'%Y-%m-%d')", 'date(createdatetime)').replaceAll(' FOR UPDATE', '');
  const sql = {
    rows(query, args) { return db.prepare(local(query)).all(...args).map(row => Object.values(row).map(String)); },
    value(query, args) { return this.rows(query, args)[0][0]; },
    transaction(statements) {
      state.beforeTransaction();
      db.exec('BEGIN IMMEDIATE');
      try {
        let guard;
        for (let { query, parameters } of statements) {
          query = local(query);
          if (query.includes(' INTO @carlos_owned_inr_receipts')) {
            guard = Object.values(db.prepare(query.replace(' INTO @carlos_owned_inr_receipts', '')).get(...parameters))[0];
          } else if (query.includes('@carlos_owned_inr_receipts')) {
            db.prepare(query.replace('@carlos_owned_inr_receipts', '?')).run(guard, ...parameters);
          } else db.prepare(query).all(...parameters);
        }
        db.exec('COMMIT');
      } catch (error) { db.exec('ROLLBACK'); throw error; }
    },
  };
  const session = { sql, patient: '42', marker, cleanup(callback) { state.cleanup = callback; },
    context: { browser: () => ({ isConnected: () => state.connected }) } };
  const insert = (id, uuid, name, resourceType = type) =>
    db.prepare('INSERT INTO ResourceStorage(id,uuid,resourceType,resourceName) VALUES (?,?,?,?)').run(id, uuid, resourceType, name);
  registerInrCleanup(session, () => db.exec(`DELETE FROM billinginr WHERE billinginr_no=7 AND ${INR_SOURCE_WITHOUT_RECEIPTS}`));
  const retireSource = state.cleanup;
  delete state.cleanup;
  return { db, state, insert, retireSource,
    track: correctedDate => trackInrBillingReceipts(session, '7', marker + '-A8', '123', '2027-01-09', correctedDate),
    sourceCount: () => db.prepare('SELECT COUNT(*) AS n FROM billinginr').get().n,
    ids: () => db.prepare('SELECT id FROM ResourceStorage ORDER BY id').all().map(row => row.id) };
}

test('only the new and carried receipts are deleted, using the UUIDs the database supplied', { skip: !DatabaseSync }, t => {
  const f = fixture(t);
  f.insert(90, firstUuid, 'billinginr/71/2027-01-09');
  f.insert(91, secondUuid, fresh, 'OTHER');
  f.track();
  f.insert(1, firstUuid, fresh); f.insert(2, secondUuid, carried);
  f.state.cleanup();
  assert.deepEqual(f.ids(), [90, 91]);
  f.retireSource();
  assert.equal(f.sourceCount(), 0);
});

test('one explicitly declared corrected date extends only this source’s receipt allowance', { skip: !DatabaseSync }, t => {
  const f = fixture(t);
  f.track('2027-01-10');
  f.insert(1, firstUuid, fresh);
  f.insert(2, secondUuid, corrected);
  f.insert(90, secondUuid, 'billinginr/71/2027-01-10');
  f.state.cleanup();
  assert.deepEqual(f.ids(), [90]);
  f.retireSource();
  assert.equal(f.sourceCount(), 0);
});

test('a corrected date does not allow another day for the same source', { skip: !DatabaseSync }, t => {
  const f = fixture(t);
  f.track('2027-01-10');
  f.insert(1, firstUuid, fresh);
  f.insert(2, secondUuid, 'billinginr/7/2027-01-11');
  assert.throws(f.state.cleanup, /retained/);
  assert.deepEqual(f.ids(), [1, 2]);
  f.retireSource();
  assert.equal(f.sourceCount(), 1);
});

test('a connected browser retains the source even before any receipt appears', { skip: !DatabaseSync }, t => {
  const f = fixture(t);
  f.track();
  f.state.connected = true;
  assert.throws(f.state.cleanup, /browser close is unconfirmed/);
  assert.throws(f.retireSource, /browser close is unconfirmed/);
  assert.equal(f.sourceCount(), 1);
  assert.deepEqual(f.ids(), []);
  f.state.connected = false;
  f.state.cleanup();
  f.retireSource();
  assert.equal(f.sourceCount(), 0);
});

test('a preexisting source receipt prevents any cleanup registration', { skip: !DatabaseSync }, t => {
  const f = fixture(t);
  f.insert(1, firstUuid, fresh);
  assert.throws(f.track, /already has a receipt/);
  assert.equal(f.state.cleanup, undefined);
  assert.deepEqual(f.ids(), [1]);
});

for (const [label, change] of [
  ['duplicate date', f => f.insert(3, firstUuid, carried)],
  ['duplicate UUID', f => f.db.prepare('UPDATE ResourceStorage SET uuid=? WHERE id=2').run(firstUuid)],
  ['unexpected date', f => f.insert(3, firstUuid, 'billinginr/7/2025-02-10')],
  ['stored file', f => f.db.exec("UPDATE ResourceStorage SET fileContents=X'00' WHERE id=2")],
  ['changed chart owner', f => f.db.exec("UPDATE demographic SET last_name='different'")],
  ['connected browser', f => { f.state.connected = true; }],
]) {
  test('cleanup preserves all records on ' + label, { skip: !DatabaseSync }, t => {
    const f = fixture(t); f.track();
    f.insert(1, firstUuid, fresh); f.insert(2, secondUuid, carried);
    change(f);
    const expected = f.ids();
    assert.throws(f.state.cleanup, /retained|ownership changed/);
    assert.deepEqual(f.ids(), expected);
    if (f.state.connected) assert.throws(f.retireSource, /browser close is unconfirmed/);
    else f.retireSource();
    assert.equal(f.sourceCount(), 1);
  });
}

for (const [label, change] of [
  ['a replacement UUID', f => f.db.prepare('UPDATE ResourceStorage SET uuid=? WHERE id=2').run(firstUuid)],
  ['a duplicate date', f => f.insert(3, firstUuid, fresh)],
  ['a changed source', f => f.db.exec("UPDATE billinginr SET provider_no='456'")],
]) {
  test('the delete rechecks all captured rows after ' + label, { skip: !DatabaseSync }, t => {
    const f = fixture(t); f.track();
    f.insert(1, firstUuid, fresh); f.insert(2, secondUuid, carried);
    f.state.beforeTransaction = () => change(f);
    assert.throws(f.state.cleanup, /receipts remain/);
    assert.deepEqual(f.ids().slice(0, 2), [1, 2]);
    f.retireSource();
    assert.equal(f.sourceCount(), 1);
  });
}
