/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const {failedLoginText, throwawayLoginFixture} = require('./lib/throwaway-login-fixture');
test('login fixture validates ownership before SQL and does not mutate during construction', () => {
  let calls = 0;
  const sql = {value: () => { calls++; throw new Error('unexpected SQL'); }};
  for (const marker of ['not-owned', 'FAKE-PW1', 'FAKE-PW0123456789abcdeg']) {
    assert.throws(() => throwawayLoginFixture({sql, marker}), /run marker/);
  }
  const fixture = throwawayLoginFixture({sql, marker: 'FAKE-PW0123456789abcdef', provider: '1', testUser: 'FAKE'});
  assert.equal(fixture.username, 'FAKEPW0123456789abcdef');
  assert.equal(fixture.providerNo, null);
  assert.equal(calls, 0);
});
test('missing source login refuses before creating a throwaway identity', () => {
  const statements = [];
  const fixture = throwawayLoginFixture({sql: {value: query => { statements.push(query); return '0'; }},
    marker: 'FAKE-PW0123456789abcdef', provider: '1', testUser: 'FAKE'});
  assert.throws(() => fixture.create(), /no single security row/);
  assert.equal(statements.length, 1);
  assert.equal(fixture.providerNo, null);
});
test('a refused login is expected in the wording of the form it was typed into', () => {
  // login/index.jsp names the PIN in its refusal exactly when it offers the PIN box, so a
  // check that classified both forms by one wording would misread every PIN-form refusal.
  const bundle = fs.readFileSync(path.join(__dirname, '..', 'src', 'main', 'resources', 'oscarResources_en.properties'), 'utf8');
  const english = key => bundle.split('\n').find(line => line.startsWith(`${key}=`)).slice(key.length + 1).trim();
  assert.equal(failedLoginText(true), english('loginApplication.formFailedLabelWithPin'));
  assert.equal(failedLoginText(false), english('loginApplication.formFailedLabel'));
  assert.notEqual(failedLoginText(true), failedLoginText(false));
  const page = fs.readFileSync(path.join(__dirname, '..', 'src', 'main', 'webapp', 'WEB-INF', 'jsp', 'login', 'index.jsp'), 'utf8');
  const pinCondition = '<% if (MfaManager.isOscarLegacyPinEnabled()) { %>';
  assert.match(page, /<% if \(MfaManager\.isOscarLegacyPinEnabled\(\)\) \{ %>\s*<fmt:message key="loginApplication\.formFailedLabelWithPin"\/>/);
  const message = page.indexOf('loginApplication.formFailedLabelWithPin');
  const boxGuard = page.indexOf(pinCondition, message);
  const pinBox = page.indexOf('id="pin"');
  assert.ok(message > 0 && boxGuard > message && boxGuard < pinBox,
    'the PIN box is rendered under the same condition that names the PIN in the refusal');
});
