// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Compare an edited result with a fixed snapshot of the program's table,
// including which cell the UI marks. No clinical validity claim.
'use strict';
const { run, check, env } = require('./local');
const tables = {
  M: [
    [3.3, 1.8, 2.7, 4.2, 6.3, 9.2],
    [3.9, 1.9, 3, 4.6, 7, 10.4],
    [4.9, 2.5, 3.6, 5.4, 7.9, 11.6],
    [5.9, 3, 4.3, 6.2, 8.8, 13],
    [7.6, 3.4, 5.1, 7.4, 10.9, 16.2],
    [10.4, 4.1, 6.3, 9.6, 14.4, 21.5],
    [13.1, 5.3, 7.7, 11.1, 15.8, 23.2],
    [13.1, 5.3, 7.5, 10.4, 14.3, 21.4],
  ],
  F: [
    [6, 2.4, 3.8, 5.9, 9.2, 13.9],
    [7.8, 2.6, 4.1, 6.7, 10.7, 16.8],
    [10.6, 3.2, 5.1, 8.2, 13, 20.5],
    [14.3, 4, 6.3, 10, 15.6, 24.9],
    [18.9, 4.3, 7.1, 11.5, 18.3, 29.8],
    [22.9, 4.2, 7, 11.8, 19.4, 32.6],
    [26.5, 4.6, 7.7, 12.7, 20.5, 34.4],
    [27, 4.5, 7.4, 12, 19.1, 33.1],
  ],
};
const options = ['1', '0', '-1', '-2', '< -2.5'];
function cases() {
  const out = [];
  for (const sex of ['F', 'M'])
    for (const [i, age] of [50, 59, 64, 69, 74, 79, 84, 85].entries())
      for (const [j, label] of options.entries()) {
        out.push({ key: 'fracture-' + sex + age + '-col' + (j + 1), sex, age, i, j, label });
      }
  return out;
}
async function calculate(p, sex, age, label) {
  const form = p.locator('form[name=calCorArDi]');
  await form.locator('[name=sex][value=' + sex + ']').check();
  await form.locator('[name=age]').fill(String(age));
  await form.locator('[name=tScore]').selectOption({ label });
  await form.locator('input[type=button]').first().click();
}
async function visit({ p, base }, t) {
  if (p.url() === 'about:blank') {
    const r = await p.goto(base + '/encounter/calculators/ViewOsteoporoticFracture');
    if (env.ROUND_DEBUG) console.error('HTTP %d %s', r.status(), await p.title());
  }
  const { i, j, age, sex, label } = t;
  // First use a different sex, band and score on the same open calculator.
  const other = sex === 'F' ? 'M' : 'F';
  await calculate(p, other, i === 0 ? 86 : 51, options[(j + 2) % 5]);
  await calculate(p, sex, age, label);
  const ui = await p.evaluate(
    ({ i, j }) => {
      const cell = (row, col) => document.getElementById('cell[' + (row + 1) + '][' + col + ']');
      const cells = [...document.querySelectorAll('td[id^="cell["]')];
      const colored = (style) =>
        cells
          .filter(style)
          .map((c) => c.id)
          .sort();
      const headers = cell(0, 0).parentElement.previousElementSibling;
      return {
        label: headers.cells[j + 1].innerText.replace(/\s/g, ''),
        value: document.querySelector('textarea[name=prediction]').value,
        row: Array.from({ length: 6 }, (_, k) => Number(cell(i, k).innerText)),
        focus: colored((c) => c.style.color === 'rgb(255, 0, 0)'),
        band: colored((c) => c.style.background === 'rgb(204, 204, 255)'),
      };
    },
    { i, j }
  );
  const table = tables[sex][i];
  const id = (k) => 'cell[' + (i + 1) + '][' + k + ']';
  const expected = [
    table[j + 1],
    table[0],
    table,
    [id(j + 1)],
    Array.from({ length: 7 }, (_, k) => id(k)),
    label.replace(/\s/g, ''),
  ];
  const actual = [
    Number(ui.value.match(/10 Year Probability:\s*([\d.]+)\s*%/i)?.[1]),
    Number(ui.value.match(/Overall average Probability:\s*([\d.]+)\s*%/i)?.[1]),
    ui.row,
    ui.focus,
    ui.band,
    ui.label,
  ];
  if (env.ROUND_DEBUG) console.error(t.key, actual);
  check(
    t,
    'prediction / average / row / selected cell / band / T-score heading',
    expected,
    actual,
    'Change from ' + other + ' to ' + sex + ', age ' + age + ', T-score ' + label
  );
}
if (require.main === module) run({ plan: cases, visit });
module.exports = { cases, calculate };
