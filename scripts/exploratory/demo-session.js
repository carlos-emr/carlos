// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// #7277. Opt-in only on the isolated Ontario demo described in the report.
'use strict';

const assert = require('node:assert/strict');
const {before, after} = require('node:test');
const h = require('../lib/playwright-harness');
const {randomBytes} = require('node:crypto');
const {cleanupOwnedWorkflow} = require('../lib/workflow-session');

let config, sql, browser, context, schedule;
const recorder = h.createRecorder();
let prepare;
const marker = 'FAKE-PW' + randomBytes(8).toString('hex');
const cleanups = [];
let patient;
before(async () => {
  assert.equal(process.env.QA_7277_DISPOSABLE, 'yes', 'Requires a disposable demo database');
  config = h.readConfig();
  assert.ok(['127.0.0.1', 'localhost'].includes(new URL(config.baseUrl).hostname));
  sql = h.createSqlRunner(config.mysql);
  browser = await h.launchBrowser(config);
  context = await h.newContext(browser, config);
  context.setDefaultTimeout(30000);
  schedule = await h.login(context, config, recorder);
  patient = sql.insertId(`INSERT INTO demographic
    (last_name,first_name,year_of_birth,month_of_birth,date_of_birth,sex,patient_status,
    provider_no,hc_type,province,roster_status,lastUpdateDate)
    VALUES (?,'Workflow','1980','01','02','F','AC','999998','ON','ON','NR',NOW())`, [marker]);
  assert.match(patient, /^[1-9]\d*$/);
  if (prepare) await prepare();
});
after(async () => {
  if (patient) await cleanupOwnedWorkflow({browser, sql, patient, marker, cleanups});
  else {
    await browser?.close();
    sql?.dispose();
  }
});

async function visit(t, path) {
  const page = await context.newPage();
  t.after(() => page.close());
  await h.gotoApp(page, config.baseUrl, path, 'load');
  return page;
}

module.exports = () => ({config, context, sql, patient, schedule, marker, cleanups, visit, recorder});
module.exports.prepare = fn => { prepare = fn; };
