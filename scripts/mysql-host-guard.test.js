/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const test = require('node:test');

const { validateMysqlHost } = require('./eform-local-playwright-utils');

// The fixture-writing Playwright checks seed and delete database rows, so the
// MySQL host they are pointed at must be loopback unless the caller opts in for
// a disposable non-local test database.
test('validateMysqlHost accepts loopback hosts without an opt-in', () => {
  for (const host of ['localhost', '127.0.0.1', '::1', '0:0:0:0:0:0:0:1']) {
    assert.equal(validateMysqlHost(host, {}), host);
  }
});

// The return value is what createSqlRunner hands to `mysql -h`, so it must be
// the form the guard actually validated. Returning the caller's spelling would
// send brackets, surrounding whitespace or mixed case to the client -- the
// guard passes and the connection then fails, or reaches a different host.
test('validateMysqlHost returns the normalised host, not the spelling it was given', () => {
  assert.equal(validateMysqlHost('[::1]', {}), '::1');
  assert.equal(validateMysqlHost('LOCALHOST', {}), 'localhost');
  assert.equal(validateMysqlHost('  127.0.0.1  ', {}), '127.0.0.1');
});

test('validateMysqlHost refuses non-loopback hosts without ALLOW_NON_LOCAL_MYSQL_HOST=true', () => {
  for (const host of ['db.example.com', '10.0.0.5', '192.168.1.20', '', undefined]) {
    assert.throws(() => validateMysqlHost(host, {}), /non-loopback MYSQL_HOST/);
    assert.throws(() => validateMysqlHost(host, { ALLOW_NON_LOCAL_MYSQL_HOST: 'yes' }), /non-loopback MYSQL_HOST/);
  }
});

test('validateMysqlHost allows a non-loopback host only with the explicit opt-in', () => {
  assert.equal(validateMysqlHost('db.example.com', { ALLOW_NON_LOCAL_MYSQL_HOST: 'true' }), 'db.example.com');
});

test('empty MySQL hosts are refused even with explicit non-local opt-in',()=>{
  for(const host of ['',undefined,'   '])assert.throws(()=>validateMysqlHost(host,{ALLOW_NON_LOCAL_MYSQL_HOST:'true'}),/must not be empty/);
});
