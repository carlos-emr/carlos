// SPDX-License-Identifier: GPL-2.0-or-later
// History page boundaries after a late import, correction or archived duplicate.
'use strict';
const { assert, quote, day, step, run, record, env } = require('./local');
const types = ['A1C', 'BP', 'LDL', 'WT', 'HDL', 'ACR', 'EGFR', 'SCR', 'BMI', 'TG', 'FBS', 'HR'];
const values = (n) => [
  (5 + (n % 60) / 10).toFixed(1),
  102 + (n % 65) + '/' + (67 + (n % 26)),
  (1 + (n % 32) / 10).toFixed(1),
  (52 + (n % 374) / 10).toFixed(1),
  (0.7 + (n % 16) / 10).toFixed(1),
  ((n % 140) / 10).toFixed(1),
  String(45 + (n % 61)),
  String(56 + (n % 76)),
  (19 + (n % 143) / 10).toFixed(1),
  (1 + (n % 31) / 10).toFixed(1),
  (4 + (n % 79) / 10).toFixed(1),
  String(54 + (n % 52)),
];
const sizes = [52, 53, 74, 98, 99, 100, 102, 103, 124, 149, 150, 152, 153, 174, 199];
const planData = Array.from({ length: 360 }, (_, k) => {
  const patient = 741000 + Math.floor(k / 3);
  const type = types[k % 12];
  const profile = Math.floor(k / 12);
  const count = sizes[profile % 15];
  const mode = profile < 15 ? 'entered-late' : 'same-time';
  const key = 'history-' + patient + '-' + type;
  return { patient, type, key, count, mode, profile };
});
function entries({ patient, type, count, mode, profile }) {
  const series = [];
  // Every 50-row break splits a tied observation group. For the late-entry cohort
  // make entry time disagree with import ID order. Insert by comment so primary keys do not track observation time.
  for (let k = count - 1; k >= 0; k--) {
    const boundary = Math.round((k + 0.5) / 50) * 50;
    const tied = boundary > 0 && k >= boundary - 2 && k < boundary + 2;
    const dt = day('2026-10-30', -(tied ? boundary : k) * (5 + (profile % 7)));
    const time = ['00:00', '08:01', '12:45', '23:59'][(profile + (tied ? boundary : k)) % 4] + ':00';
    const observed = dt + ' ' + time;
    const entered = tied && mode === 'entered-late' ? day(dt, 1 + (k % 4)) + ' 13:01:22' : observed;
    const instruction = ['Office', 'Home & clinic', 'Prior system', 'Outside lab'][k % 4];
    const comment =
      'Scale' + patient + ' ' + type + ' ' + k + ' ' + ['recheck', 'café', 'A & B', '< 5', 'follow-up'][k % 5];
    series.push([
      type,
      patient,
      k % 3 === 0 ? '741900' : '999998',
      values(patient + k)[types.indexOf(type)],
      instruction,
      comment,
      observed,
      entered,
    ]);
  }
  return series.sort((a, b) => a[5].localeCompare(b[5]));
}
function setup({ sql }) {
  for (const query of [
    'SELECT COUNT(*) FROM demographic WHERE demographic_no BETWEEN 741000 AND 741119',
    "SELECT COUNT(*) FROM provider WHERE provider_no='741900'",
    'SELECT COUNT(*) FROM measurements WHERE demographicNo BETWEEN 741000 AND 741119',
    'SELECT COUNT(*) FROM measurementsDeleted WHERE demographicNo BETWEEN 741000 AND 741119',
  ])
    assert.equal(sql.value(query), '0');
  sql.execute(
    "INSERT INTO provider(provider_no,last_name,first_name,provider_type,status,lastUpdateDate) VALUES ('741900','FAKE-HISTORY','Relief','doctor','1',NOW())"
  );
  sql.execute(
    'INSERT INTO demographic(demographic_no,last_name,first_name,year_of_birth,month_of_birth,date_of_birth,sex,patient_status,provider_no,hc_type,province,roster_status,lastUpdateDate) VALUES ' +
      Array.from(
        { length: 120 },
        (_, i) =>
          '(' +
          (741000 + i) +
          ",'FAKE-H" +
          (741000 + i) +
          "','Review','" +
          (1937 + (i % 64)) +
          "','02','16','" +
          (i % 2 ? 'M' : 'F') +
          "','AC','999998','ON','ON','NR',NOW())"
      ).join(',')
  );
  const all = planData.flatMap(entries);
  for (let i = 0; i < all.length; i += 600) {
    sql.execute(
      'INSERT INTO measurements(type,demographicNo,providerNo,dataField,measuringInstruction,comments,dateObserved,dateEntered) VALUES ' +
        all
          .slice(i, i + 600)
          .map((row) => '(' + row.map(quote).join(',') + ')')
          .join(',')
    );
  }
}
const keyFor = (patient, type) => 'history-' + patient + '-' + type;
function read({ sql }, deleted = false) {
  const grouped = new Map();
  for (const [id, patient, type, provider, value, instruction, comment, observed, entered] of sql.rows(
    'SELECT ' +
      (deleted ? 'originalId' : 'id') +
      ',demographicNo,type,providerNo,dataField,measuringInstruction,comments,dateObserved,dateEntered FROM ' +
      (deleted ? 'measurementsDeleted' : 'measurements') +
      ' WHERE demographicNo BETWEEN 741000 AND 741119'
  )) {
    const key = keyFor(patient, type);
    if (!grouped.has(key)) grouped.set(key, []);
    grouped.get(key).push({ id, patient, type, provider, value, instruction, comment, observed, entered });
  }
  for (const list of grouped.values())
    list.sort(
      (a, b) =>
        b.observed.localeCompare(a.observed) || b.entered.localeCompare(a.entered) || Number(b.id) - Number(a.id)
    );
  return grouped;
}
function plan(args) {
  assert.equal(
    args.sql.value(
      "SELECT COUNT(*) FROM demographic WHERE demographic_no BETWEEN 741000 AND 741119 AND last_name=concat('FAKE-H',demographic_no)"
    ),
    '120'
  );
  const grouped = read(args);
  return planData.map((t) => ({ ...t, rows: grouped.get(t.key) }));
}
const changed = new Map();
const view = (r) => [
  r.type,
  r.provider === '999998' ? 'doctor carlosdoc' : 'Relief FAKE-HISTORY',
  r.instruction,
  r.value,
  r.comment,
  r.observed.slice(0, 10),
  r.entered.slice(0, 10),
  r.id,
];
async function pageRows(p) {
  await p.locator('tr.data').first().waitFor();
  return p.locator('tr.data').evaluateAll((es) =>
    es.map((e) => [
      ...Array.from(e.cells)
        .slice(0, 7)
        .map((c) => c.textContent.trim()),
      e.querySelector('input')?.value,
    ])
  );
}
async function visit({ base, p }, task) {
  const { patient, type, rows, key, count, mode } = task;
  assert.equal(rows.length, count, 'Already tested or missing fixture');
  const url = base + '/encounter/oscarMeasurements/SetupDisplayHistory?type=' + type + '&demographicNo=' + patient;
  assert.equal((await p.goto(url, { waitUntil: 'domcontentloaded' })).status(), 200);
  const seen = [];
  let last;
  for (let i = 0; i < Math.ceil(count / 50); i++) {
    if (i) await step(p, p.locator('a[rel=next]'));
    last = await pageRows(p);
    if (env.SCALE_DEBUG) console.error(key, i, last.length, last[0], rows[i * 50] && view(rows[i * 50]));
    seen.push(...last);
    assert.equal(await p.locator('a[rel=prev]').count(), Number(i > 0));
    assert.equal(await p.locator('a[rel=next]').count(), Number(i < Math.ceil(count / 50) - 1));
  }
  const errors =
    rows.filter((x, i) => JSON.stringify(view(x)) !== JSON.stringify(seen[i])).length +
    Math.abs(seen.length - count);
  record(key + '-traverse', key, 'mismatched history rows', 0, errors, mode + ' / ' + count + ' readings');
  if (errors) throw Error('Confirm row identity before selecting for archiving');
  const ids = [last[0].at(-1), last.at(-1).at(-1)];
  assert.equal(new Set(ids).size, 2);
  for (const id of ids) await p.locator('input[name=deleteCheckbox][value="' + id + '"]').check();
  await step(p, p.locator('input[onclick="submit();"]'));
  const after = await pageRows(p);
  if (env.SCALE_DEBUG) console.error('deletion', p.url(), after.length, after[0]);
  changed.set(key, { rows, ids, after, mode, count });
}
function verify(args) {
  const active = read(args),
    archive = read(args, true);
  for (const [key, { rows, ids, after, mode, count }] of changed) {
    const expected = rows.filter((r) => !ids.includes(r.id));
    const selected = rows.filter((r) => ids.includes(r.id));
    const issues = [];
    if (JSON.stringify(archive.get(key)) !== JSON.stringify(selected)) issues.push('archive');
    if (JSON.stringify(active.get(key)) !== JSON.stringify(expected)) issues.push('survivors');
    if (JSON.stringify(after) !== JSON.stringify(expected.slice(0, 50).map(view))) issues.push('refresh');
    record(
      key + '-archive',
      key,
      'two archived, survivors intact, newest page refreshed',
      'match',
      issues.join('+') || 'match',
      mode + ' / list ' + count + ' to ' + (count - 2)
    );
  }
}
if (require.main === module)
  run({ setup, plan, visit, verify }).catch((e) => {
    console.error(e.stack.slice(0, 600));
    process.exitCode = 2;
  });
module.exports = { planData, read };
