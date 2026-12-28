#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// The flowsheet print's "out of range" view (TemplateFlowSheetPrint.jsp, show=outOfRange) must keep every reading
// a decision-support rule flagged (#6878), and mark each in the colour the flowsheet gives its flag. The stock
// universal "CDM Indicators" flowsheet (diab3) rates BP with diab-BP.drl, which flags a reading above target on both
// components as "HIGH 1" and one above target on one component as "HIGH". The most severe BP readings must neither
// disappear from the print nor look like values in range. A flag without a colour, which no stock flowsheet has, is
// covered by TemplateFlowSheetPrintJspIntegrationTest.
//
// Fixtures: three BP readings of the run-owned synthetic patient, removed after the run.

const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');

const READINGS = [
  { value: '150/95', date: '2026-01-05', flag: 'HIGH 1', shown: true, colour: 'rgb(224, 0, 0)' },
  { value: '140/75', date: '2026-01-06', flag: 'HIGH', shown: true, colour: 'rgb(128, 5, 23)' },
  { value: '120/70', date: '2026-01-07', flag: null, shown: false },
];

async function openPrint(s, show) {
  const query = new URLSearchParams({ demographic_no: s.patient, template: 'diab3' });
  if (show) query.set('show', show);
  const page = await s.context.newPage();
  await h.gotoApp(page, s.config.baseUrl, `/encounter/oscarMeasurements/ViewTemplateFlowSheetPrint?${query}`);
  await h.assertNotErrorPage(page, 'CDM Indicators print');
  return page;
}

function reading(page, value) {
  return page.locator('.preventionProcedure').filter({ hasText: value });
}

if (require.main === module) {
  runWorkflow('flowsheet-print-out-of-range', async s => {
    const { sql, patient, provider } = s;
    s.cleanup(() => {
      sql.execute(`DELETE FROM measurements WHERE demographicNo=${patient} AND type='BP'`);
      h.assert(sql.value(`SELECT COUNT(*) FROM measurements WHERE demographicNo=${patient}`) === '0',
        'Owned BP readings were not removed');
    });
    for (const { value, date } of READINGS) {
      sql.execute(`INSERT INTO measurements (type,demographicNo,providerNo,dataField,measuringInstruction,
        comments,dateObserved,dateEntered) VALUES ('BP',${patient},${h.sqlString(provider)},${h.sqlString(value)},
        '','',${h.sqlString(date)},NOW())`);
    }

    await s.step('the full print lists every BP reading', async () => {
      const page = await openPrint(s);
      for (const { value } of READINGS) {
        h.assert(await reading(page, value).count() === 1, `The print does not list the ${value} reading`);
        h.assert(await reading(page, value).isVisible(), `The full print hides the ${value} reading`);
      }
      await page.close();
    });

    await s.step('the out-of-range print keeps every flagged reading, in the colour of its flag', async () => {
      const page = await openPrint(s, 'outOfRange');
      for (const { value, flag, shown, colour } of READINGS) {
        const row = reading(page, value);
        h.assert(await row.count() === 1, `The out-of-range print does not render the ${value} reading`);
        h.assert(await row.isVisible() === shown,
          `The out-of-range print ${shown ? 'hides' : 'shows'} the ${value} reading (${flag || 'in range'})`);
        if (shown) {
          const background = await row.locator('p').first().evaluate(p => p.style.backgroundColor);
          h.assert(background === colour,
            `The ${value} reading (${flag}) is ${background ? `coloured ${background}` : 'uncoloured'}, expected ${colour}`);
        }
      }
      await page.close();
    });
  }, { openMaster: false });
}

module.exports = { READINGS };
