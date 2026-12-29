// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Run each application separately. Never accept an arbitrary host or database.
'use strict';
const { dockerDb, withFixtureLock } = require('../../fixture-db');
const h = require('../../../lib/playwright-harness');
const { assert, env, step } = require('../local');
const { login, config, app, base, legacy } = require('../../billing-pairs');
function record(id, area, expected, observed, detail = '') {
  console.log(JSON.stringify({ app, id, area, expected, observed, detail }));
}
function run({ setup, plan, visit, schema = 'oscarpaired' }) {
  async function execute() {
    assert.equal(env.QA_7277_DISPOSABLE, 'yes');
    assert.equal(env.QA_7277_SCALE, 'yes');
    assert.equal(env.QA_7277_PAIRED, 'yes');
    assert.ok(['yes', 'no'].includes(env.QA_7277_OSCAR19));
    assert.equal(String(base), legacy ? 'http://127.0.0.1:19083/oscar' : 'http://127.0.0.1:19081/carlos');
    assert.ok(['localhost', '127.0.0.1'].includes(config.mysql.host));
    assert.equal(config.mysql.database || 'carlos', 'carlos');
    assert.ok(['oscarpaired', 'oscarfollow'].includes(schema));
    const sql = legacy ? dockerDb(schema) : h.createSqlRunner(config.mysql);
    try {
      await withFixtureLock(sql, () => runCases(sql));
    } finally {
      sql.dispose();
    }
  }
  async function runCases(sql) {
    let browser;
    try {
      const args = { sql, base: String(base), legacy };
      if (env.PAIR_SEED === 'yes') {
        assert.equal(typeof setup, 'function');
        await setup(args);
      }
      const all = await plan(args);
      assert.equal(new Set(all.map((t) => t.key)).size, all.length);
      const filter = new RegExp(env.PAIR_FILTER || '.');
      const queue = all.filter((t) => filter.test(t.key)).slice(0, Number(env.PAIR_LIMIT || all.length));
      assert.ok(queue.length);
      const lanes = Number(env.PAIR_LANES || 1);
      assert.ok(Number.isInteger(lanes) && lanes > 0 && lanes <= 3);
      browser = await h.launchBrowser(config);
      const context = await login(browser);
      context.setDefaultTimeout(120000);
      context.setDefaultNavigationTimeout(120000);
      async function lane() {
        const p = await context.newPage();
        while (queue.length) {
          const t = queue.shift();
          try {
            await visit({ ...args, p, context }, t);
          } catch (e) {
            throw Error(t.key + ' ' + e.stack.slice(0, 600));
          }
        }
      }
      await Promise.all(Array.from({ length: lanes }, lane));
    } finally {
      if (browser) await browser.close();
    }
  }
  execute().catch((e) => {
    console.error(e.stack.slice(0, 780));
    process.exitCode = 2;
  });
}
module.exports = { record, run, assert, step, env };
