// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Local demo only. Each lane owns a page within the harness login.
'use strict';
const assert = require('node:assert/strict');
const h = require('../../lib/playwright-harness');
const env = process.env;
const { bulk, withFixtureLock } = require('../fixture-db');
const pad = (n) => String(n).padStart(2, '0');
const day = (from, delta = 0) => new Date(Date.parse(from) + delta * 86400000).toISOString().slice(0, 10);
const step = async (p, locator) => {
  const [res] = await Promise.all([p.waitForNavigation({ waitUntil: 'domcontentloaded' }), locator.click()]);
  assert.equal(res?.status(), 200);
};
function record(id, scope, metric, expected, observed, detail = '') {
  const pass = String(expected) === String(observed);
  console.log(JSON.stringify({ id, scope, metric, expected, observed, detail, result: pass ? 'pass' : 'review' }));
  if (!pass && process.exitCode !== 2) process.exitCode = 1;
}
async function run({ setup, plan, visit, verify, formattedNotes = false }) {
  assert.equal(env.QA_7277_DISPOSABLE, 'yes');
  assert.equal(env.QA_7277_SCALE, 'yes');
  const config = h.readConfig();
  assert.equal(
    String(config.baseUrl),
    formattedNotes ? 'http://127.0.0.1:19082/carlos' : 'http://127.0.0.1:19081/carlos'
  );
  assert.ok(['127.0.0.1', 'localhost'].includes(config.mysql.host));
  const sql = h.createSqlRunner(config.mysql);
  try {
    const execute = () => runCases({ sql, config, setup, plan, visit, verify });
    return await (env.SCALE_PLAN === 'yes' ? execute() : withFixtureLock(sql, execute));
  } finally {
    sql.dispose();
  }
}
async function runCases({ sql, config, setup, plan, visit, verify }) {
  let browser;
  try {
    const args = { sql, base: config.baseUrl };
    if (env.SCALE_SEED === 'yes') {
      assert.notEqual(env.SCALE_PLAN, 'yes', 'Planning cannot seed fixtures');
      assert.equal(typeof setup, 'function');
      await setup(args);
    }
    const all = await plan(args);
    assert.equal(new Set(all.map((x) => x.key)).size, all.length);
    const todo = all
      .filter((x) => new RegExp(env.SCALE_CASE || '.').test(x.key))
      .slice(0, Number(env.SCALE_LIMIT || all.length));
    assert.ok(todo.length);
    const size = Number(env.SCALE_LANES || 2);
    assert.ok(Number.isInteger(size) && size > 0 && size <= 4);
    if (env.SCALE_PLAN === 'yes') {
      console.log(todo.map((x) => x.key).join('\n'));
      return;
    }
    browser = await h.launchBrowser(config);
    const context = await h.newContext(browser, config);
    context.setDefaultTimeout(60000);
    context.setDefaultNavigationTimeout(120000);
    await h.login(context, config, h.createRecorder());
    let errors = 0;
    async function lane() {
      let p;
      while (todo.length && errors < 4) {
        const task = todo.shift();
        if (!p || p.isClosed()) p = await context.newPage();
        try {
          await visit({ ...args, p, context }, task);
        } catch (e) {
          errors++;
          process.exitCode = 2;
          console.error(task.key, e.stack.slice(0, 550));
          await p.close().catch(() => {});
        }
      }
    }
    await Promise.all(Array.from({ length: size }, lane));
    if (errors) throw Error('Incomplete execution. See stderr for task IDs.');
    if (verify) await verify(args);
  } finally {
    if (browser) await browser.close();
  }
}
module.exports = { assert, bulk, day, step, run, pad, record, env };
