#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// Save each finding from its labelled row. Locations and exam details must remain attached
// to the right reading even when several findings share the same observation date.
const assert = require('node:assert/strict');
const h = require('./lib/playwright-harness');
const { clickAndAwaitClose } = require('./lib/playwright-ui');
const { runWorkflow } = require('./lib/workflow-session');
const { prepareSheets, openFlowsheet, checkAddAll, ownMeasurements } = require('./lib/flowsheet-review');

const findings = {
  chf: [
    ['PEDE', 'Pitting Edema', 'Yes', 'Left ankle'],
    ['LUCR', 'Lung Crackles', 'Yes', 'Right base'],
    ['WHE', 'Wheezing', 'Yes', 'Left apex'],
  ],
  diab2: [
    ['FTE', 'Foot Exam', 'No', 'Callus on right heel'],
    ['FTLS', 'Neurological exam: 10g monofilament', 'Yes', 'Intact both sides'],
    ['NRTF', 'Neurological exam: 128Hz tuning fork D1', 'No', 'Absent left D1'],
  ],
};

async function workflow(s) {
  ownMeasurements(s);
  const chart = await prepareSheets(s, Object.keys(findings));
  const date = s.sql.value('SELECT CURDATE() - INTERVAL 2 DAY');
  for (const [template, rows] of Object.entries(findings)) {
    const sheet = await openFlowsheet(s, chart, template);
    if (template === 'chf') {
      await s.step('heart failure offers a dated input for each measurement in Add All',
        () => checkAddAll(s, sheet, template));
    }
    for (const [type, label, value, comment] of rows) {
      await s.step(`save ${label} with its exam details`, async () => {
        const link = sheet.locator(`#${type} .headPrevention a.noborder`).getByText(label, { exact: true });
        const entry = await s.popup(sheet, link, `${type}-entry`);
        assert.equal(await entry.locator('[name="inputType-0"]').inputValue(), type);
        await entry.locator('[name="date-0"]').fill(`${date} 10:15`);
        await entry.locator('[name="inputValue-0"]').selectOption(value);
        await entry.locator('[name="comments-0"]').fill(comment);
        await Promise.all([
          sheet.waitForNavigation({ waitUntil: 'domcontentloaded' }),
          clickAndAwaitClose(entry, entry.getByRole('button', { name: 'Save', exact: true })),
        ]);
        await h.assertNotErrorPage(sheet, `${label} after save`);
        assert.deepEqual(s.sql.rows(`SELECT dataField, comments, dateObserved FROM measurements
          WHERE demographicNo=? AND type=?`, [s.patient, type]), [[value, comment, `${date} 10:15:00`]]);
      });
    }
    await s.step(`${template} links each saved finding to its own numbered comment`, async () => {
      const comments = sheet.locator('h3 + ol > li');
      for (const [type, label, value, comment] of rows) {
        const row = sheet.locator(`#${type} .preventionProcedure:visible`);
        const text = (await row.innerText()).replace(/\s+/g, ' ');
        const prefix = template === 'chf' ? 'Has' : 'Normal';
        assert.ok(text.includes(`${prefix}: ${value} ${date}`), `${label} has the wrong result or date`);
        const number = Number(await row.locator('.footnote').innerText());
        assert.ok(Number.isInteger(number) && number > 0, `${label} has no comment number`);
        assert.equal(await comments.nth(number - 1).innerText(), comment, label);
      }
    });
    await sheet.close();
  }
}

if (require.main === module) runWorkflow('flowsheet-review-findings', workflow);
module.exports = { workflow };
