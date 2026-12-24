// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Software regression checks against the demo's own arithmetic and display
// contract only. No prescription is saved, sent, printed or dispensed.
'use strict';
const { run, assert, env, owned, seedPatients, day, check } = require('./local');
const { stageFromSearch } = require('../../../rx-edit-discontinue-playwright-checks');
const profiles = [
  ['lowerOutside', 'kg', 'µmol/L', 4.98],
  ['lowerInside', 'in lbs', 'mg/dL', 5.01],
  ['badUnit', 'lb', 'mmol/L', null],
  ['corrected', 'lbs', 'in mg/dL', 29.98],
  ['qualified', 'kg', 'umol/L', null],
  ['upperInside', 'kilograms', 'micromoles/L', 30.97],
  ['upperOutside', 'lb', 'μmol/L', 31.01],
  ['converted', 'in lb', 'micromol/L', 23.5],
  ['ambiguousWeight', 'units', 'mg/dL', null],
  ['correctedWeight', 'in kg', 'in umol/L', 28.3],
  ['missingUnits', 'kg', '', null],
  ['recovered', 'kg', 'mg/dL', 49.1],
];
function cases() {
  const list = [];
  for (const age of [18, 39, 62, 78, 95])
    for (const sex of ['M', 'F']) {
      const id = 751300 + list.length / profiles.length;
      const mass = 54 + (id % 10) * 3;
      for (const [i, [name, unit, crUnit, target]] of profiles.entries()) {
        const weight = unit.includes('lb') ? (mass / 0.45359237).toFixed(4) : String(mass);
        const desired = ((140 - age) * mass * (sex === 'F' ? 0.85 : 1)) / 0.8 / (target || 22);
        const cr = name === 'qualified' ? '< 60' : (desired / (crUnit.includes('mg/') ? 88.4 : 1)).toFixed(5);
        const kg = Number(weight) * (unit.includes('lb') ? 0.45359237 : 1);
        const umol = Number(cr) * (crUnit.includes('mg/') ? 88.4 : 1);
        const calculated =
          target === null ? null : Math.floor(((140 - age) * kg * (sex === 'F' ? 85 : 100)) / (80 * umol));
        if (target !== null) {
          assert.ok(umol >= 10 && umol <= 3000);
          assert.equal(calculated, Math.floor(target));
        }
        list.push({
          key: 'renal-' + age + sex + '-' + name,
          id,
          age,
          sex,
          weight,
          unit,
          cr,
          crUnit,
          calculated,
          at: day('2026-06-01', i),
        });
      }
    }
  return list;
}
const distinct = () => Array.from(new Map(cases().map((t) => [t.id, t])).values());
function setup({ sql }) {
  const rows = distinct();
  assert.equal(sql.value('SELECT COUNT(*) FROM measurements WHERE demographicNo BETWEEN 751300 AND 751309'), '0');
  seedPatients(sql, rows);
  for (const t of rows) {
    sql.execute(
      "UPDATE demographic SET year_of_birth=YEAR(CURDATE())-?,month_of_birth='01',date_of_birth='01',sex=? WHERE demographic_no=? AND chart_no=?",
      [t.age, t.sex, t.id, 'FU' + t.id]
    );
    sql.execute(
      "INSERT INTO measurements(type,demographicNo,providerNo,dataField,measuringInstruction,comments,dateObserved,dateEntered) VALUES('WT',?,'999998','62','in kg','RGstarter','2026-05-01',NOW()),('SCR',?,'999998','190','umol/L','RGstarter','2026-05-01',NOW())",
      [t.id, t.id]
    );
  }
}
function plan({ sql }) {
  assert.equal(env.SCALE_LANES, '1');
  owned(
    sql,
    distinct().map((t) => t.id)
  );
  return cases();
}
const live = new WeakMap();
async function visit({ p, sql, base }, t) {
  const { id } = t;
  const match = (r) =>
    r.url().includes('/rx/ViewRenalDosing?') && new URL(r.url()).searchParams.get('demographicNo') === String(id);
  if (live.get(p)?.id !== id) {
    await p.goto(base + '/rx/choosePatient?providerNo=999998&demographicNo=' + id);
    await p.locator('#searchString').waitFor();
    await p.waitForLoadState('networkidle');
    const [res, c] = await Promise.all([
      p.waitForResponse(match, { timeout: 45000 }),
      stageFromSearch(p, 'CIPRO 500', 'CIPRO 500MG'),
    ]);
    assert.equal(res.status(), 200);
    const panel = p.locator('#renalDosing_' + c);
    await panel.locator('table.sofT').waitFor({ state: 'attached', timeout: 20000 });
    live.set(p, { id, panel });
  }
  const panel = live.get(p).panel;
  const original = await panel.locator('[data-renal-dosing-panel]').elementHandle();
  const button = panel.getByRole('button', { name: 'Refresh', exact: true });
  if (env.ROUND_DEBUG) console.error(t.key, (await panel.innerText()).slice(0, 105));
  await button.waitFor({ state: 'visible', timeout: 5000 });
  assert.equal(
    sql.value('SELECT COUNT(*) FROM measurements WHERE demographicNo=? AND dateObserved>=?', [id, t.at]),
    '0',
    'Requires chronological updates'
  );
  sql.execute(
    "INSERT INTO measurements(type,demographicNo,providerNo,dataField,measuringInstruction,comments,dateObserved,dateEntered) VALUES('WT',?,'999998',?,?,?,?,NOW()),('SCR',?,'999998',?,?,?,?,NOW())",
    [id, t.weight, t.unit, t.key, t.at, id, t.cr, t.crUnit, t.key, t.at]
  );
  const [res] = await Promise.all([p.waitForResponse(match), button.click()]);
  await p.waitForFunction((el) => !el.isConnected, original, { timeout: 12000 });
  await original.dispose();
  const equation = (await panel.locator('table.equation').innerText()).replace(/\s+/g, ' ');
  const selected = await panel.locator('table.sofT tr.selected td:first-child').allInnerTexts();
  const displayed = equation.match(/Clcr\s+([^ ]+)\s*=/)?.[1] || 'missing';
  if (env.ROUND_DEBUG) console.error('HTTP %d %s', res.status(), equation, selected);
  const v = t.calculated;
  const want = [
    200,
    v === null ? 'N/A' : String(v),
    v !== null && v >= 5 && v <= 30 ? ['5-30'] : [],
    v === null,
    true,
    '0',
  ];
  const got = [
    res.status(),
    displayed,
    selected,
    res.headers()['x-carlos-renal-state'] === 'unusable-observations',
    await button.isVisible(),
    sql.value('SELECT COUNT(*) FROM drugs WHERE demographic_no=?', [id]),
  ];
  check(
    t,
    'refresh / clearance / highlighted range / refusal / retry / saved drugs',
    want,
    got,
    'WT ' + t.weight + ' ' + t.unit + ' / SCR ' + t.cr + ' ' + (t.crUnit || '(no unit)') + ' on ' + t.at
  );
}
if (require.main === module) run({ setup, plan, visit });
module.exports = { cases };
