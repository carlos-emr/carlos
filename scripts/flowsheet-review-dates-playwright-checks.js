#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// The ordinary Diabetes flowsheet filters the screen and its print media together.
// flowsheet-prevention-print covers the separate Custom Print workflow.
const assert = require('node:assert/strict');
const { isDeepStrictEqual } = require('node:util');
const { runWorkflow } = require('./lib/workflow-session');
const { prepareSheets, openFlowsheet, seedHistory, applyLimits, readings, vaccines } = require('./lib/flowsheet-review');

async function workflow(s) {
  const { dates, a1c, flu, pneumo } = seedHistory(s);
  const chart = await prepareSheets(s, ['diab2']);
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

  const windows = [];
  await s.step('date windows exclude earlier and later records and retain midnight vaccines', async () => {
    // The first window proves both timed readings can be shown before moving the end date.
    for (const [start, end] of [[dates[2], dates[0]], [dates[2], dates[1]], [dates[1], dates[1]]]) {
      await applyLimits(page, { start, end });
      assert.deepEqual(await vaccines(page), { flu: [dates[1]], pneumo: [] });
      windows.push(await readings(page));
    }
  });

  // #7296 compares each timestamp to midnight at the start of the final day. Only that
  // exact pattern may reach the pinned failure. Wrong dates, ordering or other losses fail here.
  const expected = [a1c.slice(0, 3), a1c.slice(1, 3), [a1c[1]]];
  await s.step('any difference is confined to the timed reading on each end date', async () => {
    const missingEndDay = expected.map(rows => rows.slice(1));
    if (!isDeepStrictEqual(windows, missingEndDay)) assert.deepEqual(windows, expected);
  });
  await s.step('include timed readings on the last selected day', async () => {
    assert.deepEqual(windows, expected);
  });
}

if (require.main === module) runWorkflow('flowsheet-review-dates', workflow);
module.exports = { workflow };
