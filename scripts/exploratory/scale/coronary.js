// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Consistency with the calculator's own points and published UI grid,
// never a clinical recommendation or a validation of the underlying model.
'use strict';
const { assert, run, record, env } = require('./local');
// Pinned tables, independent of the runtime JS and rendered result.
const tables = {
  F: {
    age: [-7, -3, 0, 3, 6, 8, 10, 12, 14, 16],
    smoke: [9, 7, 4, 2, 1],
    chol: [
      [0, 4, 8, 11, 13],
      [0, 3, 6, 8, 10],
      [0, 2, 4, 5, 7],
      [0, 1, 2, 3, 4],
      [0, 1, 1, 2, 2],
    ],
    pressure: [
      [0, 1, 2, 3, 4],
      [0, 3, 4, 5, 6],
    ],
    cut: [9, 13, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25],
    percent: ['<1', '1', '2', '3', '4', '5', '6', '8', '11', '14', '17', '22', '27', '>=30'],
  },
  M: {
    age: [-9, -4, 0, 3, 6, 8, 10, 11, 12, 13],
    smoke: [8, 5, 3, 1, 1],
    chol: [
      [0, 4, 7, 9, 11],
      [0, 3, 5, 6, 8],
      [0, 2, 3, 4, 5],
      [0, 1, 1, 2, 3],
      [0, 0, 0, 1, 1],
    ],
    pressure: [
      [0, 0, 1, 1, 2],
      [0, 1, 2, 2, 3],
    ],
    cut: [0, 5, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17],
    percent: ['<1', '1', '2', '3', '4', '5', '6', '8', '10', '12', '16', '20', '25', '>=30'],
  },
};
// Fixed vectors already exercised in gap-clinical-calculators-coronary.
const existing = new Set([
  'F-45-2-2-3-0-0',
  'M-60-1-3-4-1-1',
  'M-50-3-1-2-0-0',
  'F-70-4-4-5-1-1',
  'F-34-3-0-1-0-0',
  'M-79-2-4-3-0-1',
  'F-20-1-4-5-1-1',
]);
function plan() {
  const cases = [];
  // Hold the other factors constant across each pair. Cross every cholesterol
  // and pressure choice. Rotate therapy, smoking and HDL within each grid.
  for (let band = 0; band < 10; band++) {
    const ages = band === 9 ? [20, 79] : [34 + band * 5, 35 + band * 5];
    for (let chol = 0; chol <= 4; chol++)
      for (let bp = 1; bp <= 5; bp++) {
        let hdl = 1 + ((band + chol + bp) % 4);
        const therapy = (bp + band) % 2,
          smoke = (chol + Math.floor(band / 2)) % 2;
        for (const sex of ['F', 'M']) {
          const key = (age) => [sex, age, hdl, chol, bp, therapy, smoke].join('-');
          while (
            ages.some(
              (age) => existing.has(key(age)) || (sex === 'F' && age === 45 && hdl === 1 && chol === 0 && bp === 1)
            )
          )
            hdl = (hdl % 4) + 1;
          for (const age of ages) cases.push({ key: 'risk-' + key(age), age, sex, hdl, chol, bp, therapy, smoke });
        }
      }
  }
  assert.equal(cases.length, 1000);
  return cases;
}
const pigments = { LOW: 'rgb(153, 255, 0)', MODERATE: 'rgb(255, 255, 0)', HIGH: 'rgb(255, 0, 0)' };
function expected({ sex, age, hdl, chol, bp, therapy, smoke }) {
  const t = tables[sex],
    band = [35, 40, 45, 50, 55, 60, 65, 70, 75].filter((n) => age >= n).length;
  const decade = Math.floor(band / 2);
  const score =
    t.age[band] + (3 - hdl) + t.smoke[decade] * smoke + t.chol[decade][chol] + t.pressure[therapy][bp - 1];
  const i = t.cut.filter((x) => score >= x).length;
  // Match the documented CARLOS bands, including the male 12 point (10%) row.
  const level = score < (sex === 'F' ? 20 : 13) ? 'LOW' : score < (sex === 'F' ? 23 : 15) ? 'MODERATE' : 'HIGH';
  const prefix = sex === 'F' ? '2cell' : 'cell';
  const highlight = ['L', 'C', 'R']
    .map((k) => prefix + k + (i + 1))
    .sort()
    .join(',');
  return [score, level, t.percent[i] + '%', highlight, pigments[level]].join(' / ');
}
async function measure({ p, base, legacy }, t) {
  if (p.url() === 'about:blank')
    await p.goto(
      base +
        (legacy
          ? '/oscarEncounter/calculators/CoronaryArteryDiseaseRiskPrediction.jsp'
          : '/encounter/calculators/ViewCoronaryArteryDiseaseRiskPrediction')
    );
  const form = p.locator('form[name=calCorArDi]');
  await form.locator('[name=sex][value=' + t.sex + ']').check();
  await form.locator('[name=age]').fill(String(t.age));
  for (const [field, value] of [
    ['HDL', t.hdl],
    ['TCh', t.chol],
    ['BP', t.bp],
  ])
    await form.locator('[name=' + field + ']').selectOption(String(value));
  await form.locator('[name=treated][value=' + (t.therapy ? 'yes' : 'no') + ']').check();
  await form.locator('[name=cigs]').setChecked(Boolean(t.smoke));
  await form.locator('[name=diabetic]').uncheck();
  await form.locator('[value=Calculate]').click();
  const [prediction, grid] = await p.evaluate(() => [
    document.querySelector('textarea[name=prediction]').value,
    [...document.querySelectorAll('td[id]')]
      .filter((e) => /^2?cell[LCR]\d+$/.test(e.id))
      .map((e) => [e.id, getComputedStyle(e).backgroundColor]),
  ]);
  // Both 14-row grids reset all three columns to white before highlighting one row.
  assert.equal(new Set(grid.map(([id]) => id)).size, 84, 'Incomplete coronary risk grid');
  const cells = grid.filter(([, color]) => color !== 'rgb(255, 255, 255)');
  if (env.SCALE_DEBUG) console.error(t.key, prediction, cells);
  const points = prediction.match(/Total Point Count:\s*(-?\d+)/)?.[1];
  const risk = prediction.match(/10-year Risk:\s*(\w+)\s*-\s*(.+)/);
  const actual = [
    points,
    risk?.[1],
    risk?.[2].replace(/\s/g, ''),
    cells
      .map((c) => c[0])
      .sort()
      .join(','),
    [...new Set(cells.map((c) => c[1]))].join(','),
  ].join(' / ');
  return actual;
}
async function visit(ctx, t) {
  const actual = await measure(ctx, t);
  record(
    t.key,
    'coronary-' + t.sex,
    'points, level, percentage, highlighted cells and colour',
    expected(t),
    actual,
    'age / HDL / total cholesterol / BP / therapy / smoking in key'
  );
}
if (require.main === module)
  run({ plan, visit }).catch((e) => {
    console.error(e.stack.slice(0, 500));
    process.exitCode = 2;
  });
module.exports = { plan, expected, measure };
