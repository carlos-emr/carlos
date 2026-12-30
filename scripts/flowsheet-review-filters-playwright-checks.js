#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const h = require('./lib/playwright-harness');
const { clickAndAwaitReload } = require('./lib/playwright-ui');
const { runWorkflow } = require('./lib/workflow-session');
const { prepareSheets, openFlowsheet, checkAddAll, seedHistory, applyLimits, readings, vaccines } = require('./lib/flowsheet-review');

async function workflow(s) {
  const { sql, patient } = s;
  const { a1c, flu, pneumo } = seedHistory(s);
  const a1cNote = 'Latest A1C comment';
  const fluNote = 'Oldest Flu comment';
  s.cleanup(() => sql.execute(`DELETE x FROM preventionsExt x JOIN preventions p ON p.id=x.prevention_id
    WHERE p.demographic_no=?`, [patient]));
  sql.execute(`INSERT INTO preventionsExt(prevention_id,keyval,val)
    SELECT id,'comments',? FROM preventions WHERE demographic_no=? AND prevention_type='Flu'
    ORDER BY prevention_date ASC LIMIT 1`, [fluNote, patient]);
  sql.execute(`UPDATE measurements SET comments=? WHERE demographicNo=? AND type='A1C'
    ORDER BY dateObserved DESC LIMIT 1`, [a1cNote, patient]);

  const chart = await prepareSheets(s, ['diab2', 'COPD']);
  const page = await openFlowsheet(s, chart, 'diab2');
  const none = { flu: [], pneumo: [] };
  async function view(label) {
    await clickAndAwaitReload(page, page.getByRole('link', { name: label, exact: true }));
    await h.assertNotErrorPage(page, label);
  }

  // Browser print uses the main flowsheet's DOM. Check headings and comment footnotes
  // as well as the individual values so a filtered history leaves no stray text.
  async function checkHistory(expectedReadings, expectedVaccines, expectedComments) {
    for (const media of ['screen', 'print']) {
      await page.emulateMedia({ media });
      assert.deepEqual(await readings(page), expectedReadings, media);
      assert.deepEqual(await vaccines(page), expectedVaccines, media);
      assert.equal(await page.locator('.headPrevention [data-prevention-type]:visible').count(),
        Object.values(expectedVaccines).filter(dates => dates.length).length, media);
      assert.deepEqual(await page.locator('h3 + ol > li:visible').allInnerTexts(), expectedComments, media);
      assert.deepEqual(await page.locator('.preventionProcedure .footnote:visible').allInnerTexts(),
        expectedComments.map((_, i) => String(i + 1)), media);
    }
    await page.emulateMedia({ media: 'screen' });
  }

  await s.step('Diabetes and COPD display the complete Flu and pneumococcal history', async () => {
    await checkHistory(a1c, { flu, pneumo }, [a1cNote, fluNote]);
    const copd = await openFlowsheet(s, chart, 'COPD');
    assert.deepEqual(await vaccines(copd), { flu, pneumo });
    await checkAddAll(s, copd, 'COPD');
    await copd.close();
  });
  await s.step('a count alone limits both histories and omits older comments', async () => {
    await applyLimits(page, { count: 2 });
    await checkHistory(a1c.slice(0, 2), { flu: flu.slice(0, 2), pneumo }, [a1cNote]);
  });
  await s.step('out of range keeps just A1C values above seven', async () => {
    await view('Only out of Range');
    await checkHistory([a1c[1], a1c[3]], none, []);
  });
  await s.step('overdue hides current A1C and vaccinations and retains the missing fasting glucose', async () => {
    await view('Only overdue');
    await checkHistory([], none, []);
    assert.ok(await page.locator('#FBS').isVisible(), 'Expected the overdue FBS row');
  });
  await s.step('All restores history and selecting A1C limits the view to its two newest readings', async () => {
    await view('All');
    await checkHistory(a1c, { flu, pneumo }, [a1cNote, fluNote]);
    await page.locator('[name="selected_item"][value="A1C"]').check();
    await applyLimits(page, { count: 2 });
    assert.deepEqual(new URL(page.url()).searchParams.getAll('selectedMeasurement'), ['A1C']);
    await checkHistory(a1c.slice(0, 2), none, [a1cNote]);
    assert.ok(!await page.locator('#FBS').isVisible(), 'Unselected FBS row is visible');
  });
  await s.step('older A1C selection links also exclude vaccinations', async () => {
    await h.gotoApp(page, s.config.baseUrl,
      `/encounter/oscarMeasurements/ViewTemplateFlowSheet?demographic_no=${patient}&template=diab2&selectedItems=A1C`);
    await h.assertNotErrorPage(page, 'legacy selection');
    await checkHistory(a1c, none, [a1cNote]);
  });
  await s.step('overdue retains the Flu history when the annual vaccination is overdue', async () => {
    sql.execute(`UPDATE preventions SET prevention_date=DATE_SUB(prevention_date, INTERVAL 2 YEAR)
      WHERE demographic_no=? AND prevention_type='Flu'`, [patient]);
    const older = sql.rows(`SELECT DATE(prevention_date) FROM preventions
      WHERE demographic_no=? AND prevention_type='Flu' ORDER BY prevention_date DESC`, [patient]).flat();
    assert.equal(older.length, flu.length);
    await view('Only overdue');
    await checkHistory([], { flu: older, pneumo: [] }, [fluNote]);
  });
}

if (require.main === module) runWorkflow('flowsheet-review-filters', workflow);
module.exports = { workflow };
