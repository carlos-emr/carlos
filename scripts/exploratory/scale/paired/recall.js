// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
'use strict';
const { assert, step, run, record, env } = require('./local');
const reports = require('../recall'),
  controls = require('../recall-controls');
function setup(ctx) {
  reports.setup(ctx);
  controls.setup(ctx);
  // OSCAR maps optional contact fields as non-null. Leave them blank on the demo.
  if (ctx.legacy)
    ctx.sql.execute(
      "UPDATE demographic SET middleNames='',pref_name='',lastUpdateUser='999998',address='',city='',postal='',phone='',phone2='',email='',chart_no=concat('QA',demographic_no),family_doctor='',patient_status_date=CURDATE(),date_joined=CURDATE(),hin='',ver='' WHERE (demographic_no BETWEEN 742000 AND 742239 AND last_name=concat('FAKE-R',demographic_no)) OR (demographic_no BETWEEN 742310 AND 742322 AND last_name=concat('FAKE-PAIR',demographic_no))"
    );
}
function plan(ctx) {
  return [...controls.plan(ctx), ...reports.plan(ctx)];
}
async function visit({ base, p, legacy }, job) {
  const { key, type, asOf, code, offset, index, anchor, i } = job;
  if (p.url() === 'about:blank')
    await p.goto(base + (legacy ? '/oscarPrevention/PreventionReporting.jsp' : '/prevention/PreventionReport'));
  const field = (name) => p.locator('[name="' + name + '"]').first();
  await field('patientSet').selectOption(job.fav || job.query);
  await field('prevention').selectOption(type);
  await field('asofDate').fill(asOf);
  await step(p, field('asofDate').locator('xpath=ancestor::form').locator('input[type=submit]').first());
  if (env.PAIR_DEBUG)
    console.error(key, p.url().split('?')[0], (await p.locator('body').innerText()).slice(0, 185));
  await p.locator('#preventionTable').waitFor();
  const rows = await p.locator('#preventionTable').evaluate((table) => {
    const headers = [...table.tHead.rows[0].cells].map((c) => c.textContent.trim().toLowerCase());
    const col = headers.findIndex((h) => h.startsWith('status'));
    if (col < 0) throw Error(headers.join('|'));
    const proc = headers.findIndex((h) => h.replace(/\s+/g, '').startsWith('lastprocedure'));
    return [...table.tBodies[0].rows].map((r) => [
      r.cells[1]?.innerText.trim(),
      r.cells[col]?.innerText.trim(),
      r.cells[proc]?.innerText.match(/\d{4}-\d{2}-\d{2}/)?.[0] || '',
    ]);
  });
  if (env.PAIR_DEBUG) console.error(rows);
  const roster = new Map(rows);
  const ids = job.ids || (code ? controls.members : reports.variants.map((_, k) => String(reports.id(i, k))));
  assert.deepEqual(rows.map((r) => r[0]).sort(), ids.slice().sort());
  assert.equal(await field('asofDate').inputValue(), asOf);
  assert.equal(await field('prevention').inputValue(), type);
  const state = (id) => roster.get(id).replace(/\s+/g, ' ').trim().toLowerCase();
  if (job.ids) {
    if (env.PAIR_SCREENSHOTS && asOf === '2026-12-14')
      await p
        .locator('#preventionTable')
        .screenshot({ path: require('node:path').join(env.PAIR_SCREENSHOTS, key + '.png') });
    const dates = new Map(rows.map(([id, , date]) => [id, date]));
    if (type !== 'Flu') assert.equal(dates.get(ids[0]), '2026-11-14');
    record(key, 'date-control', job.expected, ids.map(state), { lastProcedure: ids.map((id) => dates.get(id)) });
  } else if (code) {
    const expected = offset < 0 ? 'up to date' : type === 'Flu' ? 'eligibility requires review' : 'ineligible';
    record(
      key,
      'recall-control',
      ['up to date', expected, 'up to date'],
      ids.slice(index * 3, index * 3 + 3).map(state),
      asOf
    );
  } else {
    const wanted = reports.variants.map((_, k) => reports.expected(type, anchor, k, i, asOf).toLowerCase());
    record(key, type, wanted, ids.map(state), type === 'Flu' ? (i % 2 ? 'Flu' : 'Inf') : asOf);
  }
}
if (require.main === module) run({ setup, plan, visit });
module.exports = { visit };
