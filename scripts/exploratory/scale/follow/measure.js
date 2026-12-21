// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Real Add All popup. A rejected pair must be editable in place, with
// neither chart notes nor readings committed until the final save.
'use strict';
const { assert, check, run, owned, seedPatients, env } = require('./local');
const sheets = {
  ASTH: [
    ['FEV1BF', '2.3'],
    ['FEV1AFT', '3.2'],
  ],
  COPD: [
    ['FVCBF', '3.6'],
    ['02', '97'],
  ],
  chf: [
    ['EGFR', '82'],
    ['BP', '132/83'],
  ],
  diab2: [
    ['A1C', '6.2'],
    ['LDL', '2.5'],
  ],
  hyptension: [
    ['BP', '124/80'],
    ['WT', '65'],
  ],
};
const inputs = {
  below: ['Review at next visit. ', 254, 25],
  limit: ['Review at next visit. ', 255, 255],
  early: ['Review at next visit. ', 256, 255],
  late: ['Review at next visit. ', 255, 256],
  french: ['Contrôle à domicile après dîner. ', 255, 254],
  frenchRetry: ['Contrôle à domicile après dîner. ', 254, 256],
  units: ['Trend ≥ 2.0 → 2.5 ± 0.1. ', 255, 255],
  unitsRetry: ['Trend ≥ 2.0 → 2.5 ± 0.1. ', 256, 25],
  lines: ['Standing\nRepeat after rest. ', 254, 255],
  linesRetry: ['Standing\nRepeat after rest. ', 25, 256],
  both: ['Before & after exercise. ', 256, 256],
  long: ['Series 1 + 2 / observation. ', 512, 1024],
};
function cases() {
  const tasks = [];
  for (const [profile, [unit, a, b]] of Object.entries(inputs))
    for (const [sheet, pair] of Object.entries(sheets)) {
      const id = 751600 + tasks.length;
      const fields = pair.map(([type, value], i) => {
        const tag = 'FU' + id + ' ' + type + ' ';
        const size = i ? b : a;
        const comment = (tag + unit.repeat(size)).slice(0, size - 3) + 'END';
        return { type, value, comment, at: i ? '2026-09-01 00:05' : '2026-08-31 23:55' };
      });
      tasks.push({ key: 'measure-' + sheet + '-' + profile, id, fields, sheet });
    }
  return tasks;
}
function setup({ sql }) {
  assert.equal(sql.value('SELECT count(*) FROM measurements WHERE demographicNo BETWEEN 751600 AND 751659'), '0');
  seedPatients(sql, cases());
}
function plan({ sql }) {
  const ts = cases();
  owned(
    sql,
    ts.map((t) => t.id)
  );
  return ts;
}
const unhex = (hex) => Buffer.from(hex, 'hex').toString();
async function visit({ p, base, sql }, t) {
  const { id, fields, sheet } = t;
  const saved = () =>
    sql.rows('SELECT type,id,dataField,HEX(comments),dateObserved FROM measurements WHERE demographicNo=?', [id]);
  const notes = () =>
    sql.rows('SELECT HEX(note) FROM casemgmt_note WHERE demographic_no=?', [id]).map(([hex]) => unhex(hex));
  assert.deepEqual([saved().length, notes().length], [0, 0], 'Use fresh synthetic charts');
  await p.goto(
    base + '/encounter/oscarMeasurements/ViewTemplateFlowSheet?demographic_no=' + id + '&template=' + sheet
  );
  const [entry] = await Promise.all([
    p.waitForEvent('popup'),
    p.getByText('Add All', { exact: true }).first().click(),
  ]);
  try {
    await entry.locator('#measurementForm').waitFor();
    const types = await entry.locator('[name^="inputType-"]').evaluateAll((nodes) => nodes.map((x) => x.value));
    const field = (k, f) => entry.locator('[name="' + k + '-' + types.indexOf(f.type) + '"]');
    for (const f of fields) {
      assert.ok(types.includes(f.type));
      await field('inputValue', f).fill(f.value);
      await field('date', f).fill(f.at);
      await field('date', f).press('Tab');
      await field('comments', f).fill(f.comment);
    }
    const expected = [],
      got = [];
    const metric = 'validation / retry / paired readings / note / refreshed chart';
    const detail = fields
      .map((f) => f.type + ' ' + f.value + ' at ' + f.at + ' (' + f.comment.length + ')')
      .join(' + ');
    const submit = async () => {
      const [response] = await Promise.all([
        entry.waitForResponse(
          (r) => r.request().method() === 'POST' && r.url().includes('/encounter/Measurements2?ajax=true')
        ),
        entry.locator('#saveMeasurement').click(),
      ]);
      return response;
    };
    const pair = fields.map((f) => [f.type, f.value, true, f.at + ':00', true, true]);
    const end = [true, 2, 1, ...pair];
    const invalid = fields.filter((f) => f.comment.length > 255);
    for (const [index, f] of invalid.entries()) {
      const res = await submit();
      const errors = (await res.json()).errors || [];
      if (env.FOLLOW_DEBUG) console.error(t.key, errors);
      const count = invalid.length - index;
      expected.push([count, true, true, 0, 0]);
      let intact = false,
        visible = false;
      if (errors.length) {
        await entry.locator('#errorList li').first().waitFor();
        const list = await entry.locator('#errorList li').allInnerTexts();
        visible = list.length === count && list.every((v) => v.includes('255'));
        intact = await entry.locator('#saveMeasurement').isEnabled();
        for (const row of fields) {
          for (const [k, v] of [
            ['comments', row.comment],
            ['date', row.at],
            ['inputValue', row.value],
          ])
            if ((await field(k, row).inputValue()) !== v) intact = false;
        }
      }
      got.push([errors.length, visible, intact, saved().length, notes().length]);
      if (!errors.length || got.at(-1)[3] || got.at(-1)[4] || !intact) {
        check(t, metric, [...expected, end], got, detail);
        return;
      }
      f.comment = f.comment.slice(0, 252) + 'END';
      await field('comments', f).fill(f.comment);
    }
    const reload = p.waitForNavigation({ waitUntil: 'load', timeout: 15000 }).catch(() => null);
    const close = entry.waitForEvent('close', { timeout: 15000 }).catch(() => null);
    const res = await submit();
    const refreshed = await reload;
    await close;
    const db = saved(),
      chart = notes();
    const actual = [res.ok() && entry.isClosed() && refreshed?.ok() === true, db.length, chart.length];
    for (const f of fields) {
      const row = db.find(([type]) => type === f.type);
      if (!row) {
        actual.push([f.type, 'missing']);
        continue;
      }
      const [type, num, value, comment, at] = row;
      const read = p.locator('.preventionProcedure[onclick*="&id=' + num + '&"] p').first();
      const visible = (await read.isVisible()) && (await read.innerText()).includes(f.value);
      actual.push([
        type,
        value,
        unhex(comment) === f.comment,
        at,
        chart.length === 1 && chart[0].includes(f.value + ' ' + f.comment),
        visible,
      ]);
    }
    if (env.FOLLOW_DEBUG) console.error(t.key, actual, chart[0]?.slice(0, 78));
    check(t, metric, [...expected, end], [...got, actual], detail);
  } finally {
    if (!entry.isClosed()) await entry.close();
  }
}
if (require.main === module) run({ setup, plan, visit });
module.exports = { cases };
