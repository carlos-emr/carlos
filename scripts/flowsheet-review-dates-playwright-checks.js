#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const h = require('./lib/playwright-harness');
const { clickAndAwaitReload } = require('./lib/playwright-ui');
const { runWorkflow } = require('./lib/workflow-session');
const { prepareSheets, openFlowsheet, seedHistory, applyLimits, readings, vaccines } = require('./lib/flowsheet-review');

// Each day has a newer, out-of-range midnight. Insert out of order so a sort
// by entry time or ID cannot stand in for observation time.
const days = [
  ['2024-02-29', '2024-03-01'],
  ['2024-03-10', '2024-03-11'], // Toronto spring forward
  ['2024-11-03', '2024-11-04'], // Toronto fall back
];

function seedBloodPressure({ sql, patient, provider }) {
  // seedHistory already owns and cleans up this patient's measurements.
  const samples = days.flatMap(([date, next]) => [
    [date + ' 12:34', '125/80'], [date + ' 23:59', '131/85'],
    [next + ' 00:00', '135/88'], [date + ' 00:00', '120/75'],
  ]);
  sql.transaction(samples.map(([when, value]) => ({
    query: `INSERT INTO measurements (type,demographicNo,providerNo,dataField,measuringInstruction,
      comments,dateObserved,dateEntered) VALUES ('BP',?,?,?,'sitting position','',?,NOW())`,
    parameters: [patient, provider, value, when],
  })));
  const rows = sql.rows(`SELECT DATE_FORMAT(dateObserved,'%Y-%m-%d %H:%i'), id FROM measurements
    WHERE demographicNo=? AND type='BP' ORDER BY dateObserved DESC`, [patient]);
  assert.deepEqual(rows.map(([when]) => when), samples.map(([when]) => when).sort().reverse());
  return new Map(rows);
}

async function checkPressure(page, expected, label) {
  const ids = await page.locator('.preventionProcedure[onclick*="measurement=BP&"]:visible')
    .evaluateAll(rows => rows.map(row => row.getAttribute('onclick').match(/&id=(\d+)&/)?.[1]));
  assert.deepEqual(ids, expected, label);
}

async function workflow(s) {
  const { dates, a1c, flu, pneumo } = seedHistory(s);
  const bp = seedBloodPressure(s);
  const chart = await prepareSheets(s, ['diab2', 'hyptension']);
  const page = await openFlowsheet(s, chart, 'diab2');

  await s.step('counts keep the newest readings and vaccine dates on screen and in print', async () => {
    for (const count of [1, 2, 3]) {
      await applyLimits(page, { count });
      for (const media of ['screen', 'print']) {
        await page.emulateMedia({ media });
        assert.deepEqual(await readings(page), a1c.slice(0, count), `${media} A1C, last ${count}`);
        assert.deepEqual(await vaccines(page), { flu: flu.slice(0, count), pneumo }, `${media} vaccines, last ${count}`);
      }
      await page.emulateMedia({ media: 'screen' });
    }
  });

  await s.step('include timed readings on the last selected day and retain midnight vaccines', async () => {
    for (const [start, end, expected] of [
      [dates[2], dates[0], a1c.slice(0, 3)],
      [dates[2], dates[1], a1c.slice(1, 3)],
      [dates[1], dates[1], [a1c[1]]],
    ]) {
      await applyLimits(page, { start, end });
      assert.deepEqual(await vaccines(page), { flu: [dates[1]], pneumo: [] });
      assert.deepEqual(await readings(page), expected);
    }
  });

  const sheet = await openFlowsheet(s, chart, 'hyptension');
  const dayIds = date => ['23:59', '12:34', '00:00'].map(time => bp.get(date + ' ' + time));
  await s.step('filter BP by observation day before limiting and restore history when cleared', async () => {
    for (const [date] of days) {
      await applyLimits(sheet, { start: date, end: date, count: 3 });
      await checkPressure(sheet, dayIds(date), date);
      await applyLimits(sheet, { start: date, end: date, count: 1 });
      await checkPressure(sheet, [bp.get(date + ' 23:59')], date + ' latest');
    }
    await applyLimits(sheet, { count: bp.size });
    await checkPressure(sheet, [...bp.values()], 'cleared BP range');
  });

  await s.step('Custom Print includes the same BP records through the final day only', async () => {
    await clickAndAwaitReload(sheet, sheet.getByRole('link', { name: 'Custom Print' }));
    const selection = sheet.url();
    for (const [index, [date]] of days.entries()) {
      if (index > 0) await sheet.goto(selection);
      await h.assertNotErrorPage(sheet, 'Custom Print');
      await sheet.locator('label[for="printHPBP"]').click();
      await sheet.locator('[name=printStyleBP]').selectOption('range');
      await sheet.locator('[name=sDateBP]').fill(date);
      await sheet.locator('[name=eDateBP]').fill(date);
      await clickAndAwaitReload(sheet, 'button.preview');
      await h.assertNotErrorPage(sheet, 'BP preview');
      await checkPressure(sheet, dayIds(date), date + ' preview');
      await sheet.emulateMedia({ media: 'print' });
      await checkPressure(sheet, dayIds(date), date + ' print');
      await sheet.emulateMedia({ media: 'screen' });
    }
  });
}

if (require.main === module) runWorkflow('flowsheet-review-dates', workflow);
module.exports = { workflow };
