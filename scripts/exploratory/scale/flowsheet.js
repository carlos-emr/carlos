// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Deep page changes in history must also be reflected in the flowsheet.
'use strict';
const { assert, day, run, step, record, env } = require('./local');
const { planData, read } = require('./long-history');
function groups() {
  return Array.from(Map.groupBy(planData, (t) => t.patient)).filter(([, records]) =>
    [0, 1, 6, 9, 14, 18, 24, 29].includes(records[0].profile)
  );
}
function plan(args) {
  const active = read(args),
    archived = read(args, true);
  return groups().map(([patient, records]) => {
    const sheet = patient % 4 === 2 ? 'chf' : 'diab2';
    const selected = records
      .filter((t) => !['BMI', 'HR'].includes(t.type))
      .map((t) => {
        const rows = active.get(t.key),
          deleted = archived.get(t.key);
        assert.equal(rows.length, t.count - 2);
        assert.equal(deleted.length, 2);
        return { ...t, rows, deleted };
      });
    return { key: 'sheet-' + patient, sheet, patient, selected };
  });
}
function between(rows, start, end) {
  return rows.filter((r) => r.observed.slice(0, 10) >= start && r.observed.slice(0, 10) <= end);
}
async function compare(p, task, action, wanted, detail) {
  const all = await p
    .locator('.preventionProcedure[onclick*="&id="]')
    .evaluateAll((es) =>
      es.map((e) => [
        e.getAttribute('onclick').match(/&id=(\d+)/)?.[1],
        e.checkVisibility({ opacityProperty: true, visibilityProperty: true }),
      ])
    );
  const shown = all.filter(([, on]) => on).map(([id]) => id);
  const ids = new Set(shown);
  const byId = new Map(wanted.map((r) => [r.id, r]));
  const archived = task.selected.flatMap((t) => t.deleted.map((r) => r.id));
  const leaks = all.filter(([id]) => archived.includes(id)).length;
  const absent = wanted.filter((r) => !ids.has(r.id));
  const extra = shown.filter((id) => !byId.has(id)).length;
  if (env.SCALE_DEBUG)
    console.error(
      task.key,
      action,
      shown.length,
      wanted.length,
      absent.slice(0, 2).map((r) => [r.type, r.observed]),
      all.length
    );
  const reasons = [];
  if (absent.length)
    reasons.push(
      absent.length +
        ' missing (' +
        new Set(absent.map((r) => r.observed.slice(0, 10))).size +
        ' days, ' +
        absent.filter((r) => r.observed.slice(11) === '00:00:00').length +
        ' midnight)'
    );
  if (extra) reasons.push(extra + ' extra');
  if (ids.size !== shown.length) reasons.push('duplicates');
  if (leaks) reasons.push('archived IDs present');
  record(
    (env.SCALE_NEXT_DAY === 'yes' ? 'gap-' : '') + task.key + '-' + action,
    task.sheet + '-' + action,
    'exact visible ID set and no archived DOM entries',
    'match',
    reasons.join(' / ') || 'match',
    detail + ' / ' + wanted.length + ' expected'
  );
}
async function visit({ p, base }, task) {
  const { patient, sheet, selected } = task;
  const started = Date.now();
  const first = selected[0];
  await p.emulateMedia({ media: 'screen' });
  await p.goto(
    base + '/encounter/oscarMeasurements/ViewTemplateFlowSheet?demographic_no=' + patient + '&template=' + sheet
  );
  const filter = async (n, start, end) => {
    await p.locator('#numEle').fill(String(n));
    await p.locator('#flowsheetStartDate').fill(start);
    await p.locator('#flowsheetEndDate').fill(end);
    await step(p, p.locator('input[value=go]'));
    await p.waitForLoadState('load');
  };
  // Last page and the preceding tied records. An end date in a gap avoids
  // conflating the upper date boundary with the archived-row check.
  const start = first.deleted.at(-1).observed.slice(0, 10);
  const end = day(first.rows[Math.floor((first.count - 1) / 50) * 50 - 6].observed.slice(0, 10), 1);
  await filter(200, start, end);
  await compare(
    p,
    task,
    'tail',
    selected.flatMap((s) => between(s.rows, start, end)),
    start + ' through ' + end
  );
  // Re-filter without resetting the form. Limit to three after excluding
  // newer readings. Cover early morning, noon, end of day and midnight.
  const asOf = first.rows[10 + (first.profile % 8)].observed.slice(0, 10);
  // The optional control changes only the UI boundary. Keep the original
  // expected IDs and prove that there is no observation on the following day.
  function controlDate(date) {
    if (env.SCALE_NEXT_DAY !== 'yes') return date;
    const next = day(date, 1);
    assert.ok(selected.every((s) => between(s.rows, next, next).length === 0));
    return next;
  }
  await filter(3, '', controlDate(asOf));
  await compare(
    p,
    task,
    'limit',
    selected.flatMap((s) => between(s.rows, '', asOf).slice(0, 3)),
    'last 3 through ' + controlDate(asOf)
  );
  await step(p, p.getByText('Custom Print', { exact: true }).first());
  await p.waitForLoadState('load');
  const wanted = [],
    details = [];
  for (const [i, s] of selected.entries()) {
    const t = s.type;
    const style = ['range', 'num', 'all'][(first.profile + i) % 3];
    await p.locator('label[for="printHP' + t + '"]').click();
    await p.locator('[name=printStyle' + t + ']').selectOption(style);
    if (style === 'range') {
      const last = s.rows[46].observed.slice(0, 10);
      await p.locator('[name=sDate' + t + ']').fill(start);
      await p.locator('[name=eDate' + t + ']').fill(controlDate(last));
      wanted.push(...between(s.rows, start, last));
      details.push(t + ' ' + start + ' to ' + controlDate(last));
    } else if (style === 'num') {
      const n = 5 + first.profile;
      await p.locator('[name=numEle' + t + ']').fill(String(n));
      wanted.push(...s.rows.slice(0, n));
      details.push(t + ' last ' + n);
    } else {
      wanted.push(...s.rows);
      details.push(t + ' all');
    }
  }
  await step(p, p.locator('button.preview'));
  await p.waitForLoadState('load');
  await p.emulateMedia({ media: 'print' });
  await compare(p, task, 'print', wanted, details.join(', '));
  if (env.SCALE_DEBUG) console.error(task.key, 'elapsed ms', Date.now() - started);
}
if (require.main === module)
  run({ plan, visit }).catch((e) => {
    console.error(e.stack.slice(0, 500));
    process.exitCode = 2;
  });

module.exports = { groups };
