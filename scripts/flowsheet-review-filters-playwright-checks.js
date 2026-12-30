#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const { isDeepStrictEqual } = require('node:util');
const h = require('./lib/playwright-harness');
const { clickAndAwaitReload } = require('./lib/playwright-ui');
const { runWorkflow } = require('./lib/workflow-session');
const { prepareSheets, openFlowsheet, checkAddAll, seedHistory, applyLimits, readings, vaccines } = require('./lib/flowsheet-review');

async function workflow(s) {
  const { a1c, flu, pneumo } = seedHistory(s);
  const chart = await prepareSheets(s, ['diab2', 'COPD']);
  const page = await openFlowsheet(s, chart, 'diab2');
  const restricted = {};
  async function view(label) {
    await clickAndAwaitReload(page, page.getByRole('link', { name: label, exact: true }));
    await h.assertNotErrorPage(page, label);
  }
  await s.step('Diabetes and COPD display the complete Flu and pneumococcal history', async () => {
    assert.deepEqual(await readings(page), a1c);
    assert.deepEqual(await vaccines(page), { flu, pneumo });
    const copd = await openFlowsheet(s, chart, 'COPD');
    assert.deepEqual(await vaccines(copd), { flu, pneumo });
    await checkAddAll(s, copd, 'COPD');
    await copd.close();
  });
  await s.step('out of range keeps just A1C values above seven', async () => {
    await view('Only out of Range');
    assert.deepEqual(await readings(page), [a1c[1], a1c[3]]);
    restricted.range = await vaccines(page);
  });
  await s.step('overdue hides current A1C and retains the missing fasting glucose', async () => {
    await view('Only overdue');
    assert.deepEqual(await readings(page), []);
    assert.ok(await page.locator('#FBS').isVisible(), 'Expected the overdue FBS row');
    restricted.overdue = await vaccines(page);
  });
  await s.step('All restores history and selecting A1C limits the view to its two newest readings', async () => {
    await view('All');
    assert.deepEqual(await readings(page), a1c);
    assert.deepEqual(await vaccines(page), { flu, pneumo });
    await page.locator('[name="selected_item"][value="A1C"]').check();
    await applyLimits(page, { count: 2 });
    assert.deepEqual(new URL(page.url()).searchParams.getAll('selectedMeasurement'), ['A1C']);
    assert.deepEqual(await readings(page), a1c.slice(0, 2));
    assert.ok(!await page.locator('#FBS').isVisible(), 'Unselected FBS row is visible');
    restricted.selected = await vaccines(page);
  });

  // #7767 leaves prevention rows unfiltered, still obeying the count. Do not pin other
  // omissions or extra dates. The most recent annual Flu vaccination is only eight days old.
  const none = { flu: [], pneumo: [] };
  const expected = { range: none, overdue: none, selected: none };
  await s.step('vaccine dates match either the requested views or the exact unfiltered histories', async () => {
    const unfiltered = { range: { flu, pneumo }, overdue: { flu, pneumo }, selected: { flu: flu.slice(0, 2), pneumo } };
    if (!isDeepStrictEqual(restricted, unfiltered)) assert.deepEqual(restricted, expected);
  });
  await s.step('hide unrelated vaccines in restricted views', async () => {
    assert.deepEqual(restricted, expected);
  });
}

if (require.main === module) runWorkflow('flowsheet-review-filters', workflow);
module.exports = { workflow };
