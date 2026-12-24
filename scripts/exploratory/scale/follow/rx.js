// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// A single draft changes from an integral daily course to a fractional
// interval course. Follow the parser response into the card and saved row.
'use strict';
const { run, assert, owned, seedPatients, env, check, h } = require('./local');
const { stageCustomDrugSettled, saveOnly } = require('../../../rx-stash-patient-isolation-playwright-checks');
const { enterInstructions } = require('../../../rx-prescription-lifecycle-playwright-checks');
function cases() {
  const list = [];
  for (const [form, dose, units] of [
    ['half', 0.5, '1/2 tablet'],
    ['double', 2, '2 tablets'],
    ['mixed', 1.5, '1.5 tablets'],
    ['liquid', 2.5, '2.5 mL'],
  ]) {
    for (const [days, unit] of [
      [0.99, 'D'],
      [1, 'D'],
      [1.01, 'D'],
      [1.25, 'D'],
      [1.1, 'W'],
    ]) {
      for (const hours of [1, 2, 4, 6, 8, 12]) {
        const freq = 'Q' + hours + 'H';
        const length = Math.round(days * 100) * (unit === 'D' ? 24 : 168);
        let count = 0;
        for (let at = 0; at < length; at += 100 * hours) count++;
        const qty = Math.ceil(count * dose);
        const course = days + ' ' + (unit === 'D' ? 'day' : 'week') + (days === 1 ? '' : 's');
        const sig = 'Take ' + units + ' ' + freq + ' for ' + course + '.';
        list.push({
          key: 'rx-' + form + '-' + freq + '-' + days + unit,
          id: 751000 + list.length,
          sig,
          dose,
          freq,
          days,
          unit,
          qty,
        });
      }
    }
  }
  return list;
}
function setup({ sql }) {
  seedPatients(sql, cases());
}
function plan({ sql }) {
  const rows = cases();
  owned(
    sql,
    rows.map((t) => t.id)
  );
  return rows;
}
async function visit({ p, base, sql }, t) {
  if (p.url() === 'about:blank') h.wireStrictPage(p, 'course', h.createRecorder());
  const { id, sig, dose, freq, days, unit, qty } = t;
  const name = 'FAKE-FU' + id;
  const rows = () =>
    sql.rows(
      'SELECT takemin,takemax,freqcode,duration,durunit,quantity,special FROM drugs WHERE demographic_no=? AND customName=?',
      [id, name]
    );
  assert.equal(rows().length, 0, 'Use fresh synthetic charts for saves');
  assert.equal((await p.goto(base + '/rx/choosePatient?providerNo=999998&demographicNo=' + id)).status(), 200);
  const c = await stageCustomDrugSettled(p, name);
  const starter = await enterInstructions(p, c, 'Take 1 tablet daily for 17 days.');
  assert.equal(String(starter.calQuantity), '17');
  await p.waitForFunction((c) => document.getElementById('quantity_' + c).value === '17', c);
  const r = await enterInstructions(p, c, sig);
  await p
    .waitForFunction(
      ({ c, r }) => document.getElementById('duration_' + c).value === String(r.duration),
      { c, r },
      { timeout: 4500 }
    )
    .catch(() => {});
  const card = await p.evaluate(
    (c) => ['minimum', 'maximum', 'duration', 'quantity'].map((k) => document.getElementById(k + '_' + c)?.value),
    c
  );
  const norm = (a) => [Number(a[0]), Number(a[1]), String(a[2]).toUpperCase(), Number(a[3]), a[4], Number(a[5])];
  const parsed = norm([r.takeMin, r.takeMax, r.frequency, r.duration, r.durationUnit, r.calQuantity]);
  if (env.FOLLOW_DEBUG) console.error(t.key, parsed, card);
  assert.equal(rows().length, 0);
  await saveOnly(p);
  await p.locator('#set_' + c).waitFor({ state: 'detached', timeout: 15000 });
  const saved = rows();
  const target = [dose, dose, freq, days, unit, qty];
  check(
    t,
    'edited course: parsed / card / stored / exact instructions',
    [target, [dose, dose, days, qty], target, true],
    [
      parsed,
      card.map(Number),
      saved.length === 1 ? norm(saved[0]) : saved.length,
      saved.length === 1 && saved[0][6].includes(sig),
    ],
    sig
  );
}
if (require.main === module) run({ setup, plan, visit });
module.exports = { cases };
