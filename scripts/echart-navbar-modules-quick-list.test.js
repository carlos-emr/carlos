/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
'use strict';
// The eChart navigation check opens the Dx Registry page, which records the quick list it showed as the
// provider's last-used quickListUser row and adds that row on a fresh install. These tests pin when the
// check snapshots and restores those rows: the snapshot before the browser opens, the restore after it has
// closed, on failure as well as success, and never in place of the failure the check found.
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const harness = require('./lib/playwright-harness');

const SOURCE = fs.readFileSync(path.join(__dirname, 'echart-navbar-modules-playwright-checks.js'), 'utf8');

function loadCheck({ provider = '999998', loginFailure = new Error('chart refused'), restoreFailure = null } = {}) {
  const events = [];
  const queries = [];
  const sql = {
    value(query) {
      queries.push(query);
      events.push('provider lookup');
      return provider;
    },
  };
  const stubs = {
    './lib/playwright-harness': {
      assert: harness.assert,
      sqlString: harness.sqlString,
      assertStrictPage() {},
      createRecorder: () => ({}),
      createSqlRunner(mysql) {
        assert.equal(mysql, config.mysql);
        events.push('sql');
        return sql;
      },
      launchBrowser: async () => { events.push('launch'); return { name: 'browser' }; },
      newContext: async () => ({}),
      login: async () => { events.push('login'); throw loginFailure; },
      readConfig: () => config,
      runCheck() {},
    },
    './lib/provider-quick-list-fixture': {
      providerQuickListFixture(passedSql, passedProvider) {
        assert.equal(passedSql, sql);
        events.push(`snapshot ${passedProvider}`);
        return {
          cleanup() {
            events.push('restore');
            if (restoreFailure) throw restoreFailure;
          },
        };
      },
    },
    './lib/chart-lock-cleanup': {
      closeBrowserWithChartCleanup: async browser => { events.push(`close ${browser.name}`); },
      releaseChartLocks: async () => {},
    },
    './lib/playwright-ui': {},
    './lib/playwright-link-audit': {},
    './master-record-tabs-playwright-checks': {},
  };
  const config = { testUser: 'carlosdoc', mysql: { host: '127.0.0.1' }, baseUrl: new URL('http://127.0.0.1/carlos') };
  const module = { exports: {} };
  const requireStub = name => {
    if (!Object.hasOwn(stubs, name)) throw new Error(`Unexpected dependency: ${name}`);
    return stubs[name];
  };
  requireStub.main = null;
  vm.runInNewContext(SOURCE, {
    module, exports: module.exports, require: requireStub, process: { env: {} }, console, setTimeout, URL, Promise,
  });
  return { main: module.exports.main, events, queries };
}

test('quick-list rows are snapshotted before the browser opens and restored after it closes when the check fails', async () => {
  const { main, events, queries } = loadCheck();
  await assert.rejects(main(), /^Error: chart refused$/);
  assert.deepEqual(events, ['sql', 'provider lookup', 'snapshot 999998', 'launch', 'login', 'close browser', 'restore']);
  assert.deepEqual(queries, ["SELECT provider_no FROM security WHERE user_name='carlosdoc'"]);
});

test('a failed restore is reported beside the check failure, never in its place', async () => {
  const failure = new Error('chart refused');
  const { main, events } = loadCheck({ loginFailure: failure, restoreFailure: new Error('rows drifted') });
  await assert.rejects(main(), error => {
    assert.equal(error.message, 'chart refused; the quick-list restore also failed: rows drifted');
    assert.equal(error.cause, failure);
    return true;
  });
  assert.deepEqual(events.slice(-2), ['close browser', 'restore']);
});

test('a test login without a provider opens no browser and takes no snapshot', async () => {
  const { main, events } = loadCheck({ provider: '' });
  await assert.rejects(main(), /The configured test login has no provider/);
  assert.deepEqual(events, ['sql', 'provider lookup']);
});
