// SPDX-License-Identifier: GPL-2.0-or-later
// Matched cohorts. Three readings on every date: midnight, afternoon and
// end-of-day. All dates are five days apart, so tomorrow is an empty control.
'use strict';
const { assert, step, record, run, env } = require('./local');
const { day, quote } = require('../local');
const sizes = [8, 52, 197];
const types = ['BP', 'LDL', 'FBS'];
const times = ['12:45:00', '00:00:00', '23:59:00'];
const latest = '2026-08-11';
const date = (n) => day(latest, -5 * n);
const key = (t, n) => t + '-' + n;
function series(n) {
  return types.flatMap((type, i) =>
    Array.from({ length: n }, (_, k) => [
      type,
      [108 + (k % 47) + '/' + (64 + (k % 32)), (1 + (k % 32) / 10).toFixed(1), (4 + (k % 75) / 10).toFixed(1)][i],
      date(k) + ' ' + times[i],
      key(type, k),
    ])
  );
}
function setup({ sql }) {
  assert.equal(sql.value('SELECT COUNT(*) FROM demographic WHERE demographic_no BETWEEN 743000 AND 743002'), '0');
  assert.equal(sql.value('SELECT COUNT(*) FROM measurements WHERE demographicNo BETWEEN 743000 AND 743002'), '0');
  for (const [i, n] of sizes.entries()) {
    const id = 743000 + i;
    sql.execute(
      "INSERT INTO demographic(demographic_no,last_name,first_name,year_of_birth,month_of_birth,date_of_birth,sex,patient_status,provider_no,hc_type,province,roster_status,lastUpdateDate,hin,ver,middleNames,pref_name,lastUpdateUser,address,city,postal,phone,phone2,email,chart_no,family_doctor,patient_status_date,date_joined) VALUES (?,?,'Fixture','1956','06','03','F','AC','999998','ON','ON','NR',NOW(),'','','','','999998','','','','','','',?,'',CURDATE(),CURDATE())",
      [id, 'FAKE-SHEET' + id, 'QA' + id]
    );
    sql.execute(
      'INSERT INTO measurements(type,demographicNo,providerNo,dataField,measuringInstruction,comments,dateObserved,dateEntered) VALUES ' +
        series(n)
          .reverse()
          .map(
            ([t, v, when, tag]) =>
              '(' +
              [t, id, '999998', v, t === 'BP' ? 'sitting position' : 'Normal', tag, when, when]
                .map(quote)
                .join(',') +
              ')'
          )
          .join(',')
    );
  }
}
function tasks() {
  return sizes.flatMap((n, i) =>
    (i === 0 ? ['hyptension', 'diab2', 'chf'] : ['hyptension']).map((template) => ({
      key: template + '-' + n,
      template,
      n,
      id: 743000 + i,
    }))
  );
}
function plan({ sql }) {
  return tasks().map((t) => {
    const rows = sql.rows(
      'SELECT id,type,dataField,dateObserved,comments FROM measurements WHERE demographicNo=? ORDER BY id',
      [t.id]
    );
    assert.deepEqual(
      rows.map((r) => r.slice(1)),
      series(t.n).reverse()
    );
    return { ...t, lookup: new Map(rows.map((r) => [r[0], r[4]])) };
  });
}
const actions = ['initial', 'recent', 'historical', 'tomorrow', 'all-through', 'preview', 'preview-tomorrow'];
async function visit({ p, base, legacy }, job) {
  const { id, n, template, lookup } = job;
  const active = template === 'chf' ? ['BP'] : types;
  const from = date(7),
    through = date(4),
    tomorrow = day(through, 1);
  const url =
    base +
    (legacy
      ? '/oscarEncounter/oscarMeasurements/TemplateFlowSheet.jsp'
      : '/encounter/oscarMeasurements/ViewTemplateFlowSheet') +
    '?demographic_no=' +
    id +
    '&template=' +
    template;
  async function read(action, start, first, last, limit, ms) {
    const wanted = active
      .flatMap((t) => Array.from({ length: Math.min(limit, last - first + 1) }, (_, i) => key(t, first + i)))
      .sort();
    const ids = await p
      .locator('.preventionProcedure[onclick*="&id="]:visible')
      .evaluateAll((nodes) => nodes.map((e) => e.getAttribute('onclick').match(/&id=(\d+)/)?.[1]));
    const got = ids.map((s) => lookup.get(s) || 'unexpected').sort();
    const elapsed = Math.round(performance.now() - start);
    if (env.PAIR_DEBUG) console.error(job.key, action, elapsed, got);
    record(job.key + '-' + action, 'flowsheet', wanted, got, { elapsedMs: elapsed, loadMs: ms, rows: n * 3 });
  }
  async function open() {
    await p.emulateMedia({ media: 'screen' });
    const res = await p.goto(url, { waitUntil: 'load' });
    if (res.status() !== 200 || !(await p.locator('#numEle').count())) {
      record(job.key + '-initial', 'flowsheet', 'available', 'HTTP ' + res.status() + ' / no sheet');
      return false;
    }
    return true;
  }
  const load = () => p.evaluate(() => Math.round(performance.getEntriesByType('navigation')[0].duration));
  const init = performance.now();
  if (!(await open())) return;
  await read('initial', init, 0, n - 1, 4, await load());
  for (const [name, lim, start, end, first, last] of [
    ['recent', 3, '', latest, 0, n - 1],
    ['historical', 3, from, through, 4, 7],
    ['tomorrow', 3, from, tomorrow, 4, 7],
    ['all-through', 200, from, through, 4, 7],
  ]) {
    await p.locator('#numEle').fill(String(lim));
    await p.locator('#flowsheetStartDate').fill(start);
    await p.locator('#flowsheetEndDate').fill(end);
    const when = performance.now();
    await step(p, p.locator('input[value=go]'));
    await p.waitForLoadState('load');
    await read(name, when, first, last, lim, await load());
    if (env.PAIR_TIMING === 'yes' && name === 'historical') return;
  }
  for (const [action, end] of [
    ['preview', through],
    ['preview-tomorrow', tomorrow],
  ]) {
    if (action === 'preview-tomorrow') assert.ok(await open());
    await step(p, p.getByText('Custom Print', { exact: true }).first());
    await p.waitForLoadState('load');
    for (const t of active) {
      await p.locator('label[for="printHP' + t + '"]').click();
      await p.locator('[name=printStyle' + t + ']').selectOption('range');
      await p.locator('[name=sDate' + t + ']').fill(from);
      await p.locator('[name=eDate' + t + ']').fill(end);
    }
    const when = performance.now();
    await step(p, p.locator('button.preview'));
    await p.waitForLoadState('load');
    await p.emulateMedia({ media: 'print' });
    await read(action, when, 4, 7, 200, await load());
  }
}
if (require.main === module) run({ plan, setup, visit });
module.exports = { tasks, actions, series };
