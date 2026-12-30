#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * OntarioMD flowsheet conformance items from #3900 (issues #3892 and #3893; adapted from
 * MagentaHealth/Open-O), driven from the chart the way a clinician reaches them:
 *
 *   1. Diabetes flowsheet (DE16.066): the 10g monofilament exam (FTLS) and the 128Hz
 *      tuning-fork exam at D1 (NRTF) are separate rows, and an NRTF reading entered from the
 *      flowsheet saves. NRTF is seeded by migration V1.0.32, so this also proves the migration
 *      ran on the packaged install.
 *   2. Asthma flowsheet (DE16.098): the Action Plan entry offers Provided / Revised /
 *      Reviewed (migration V1.0.33) and saves one of them.
 *   3. An Action Plan reading stored before that change ("Yes") still displays when opened
 *      for editing: selected, and disabled so it cannot be chosen for a new reading. The page
 *      says it is shown for reference only, opens read-only (Delete only), and the legacy value
 *      is not part of what the form submits, so it is never re-saved as a new reading.
 *
 * Add All must expose a dated input for each measurement on these three sheets.
 * The other two OntarioMD sheets use the same check in flowsheet-review-filters and -findings.
 * The diabetes, hypertension and asthma entries must also reach the open encounter draft.
 * The check owns a synthetic patient (runWorkflow) and removes its diagnoses and readings.
 *
 * Environment (see docs/ui-tests/deb-install-validation.md section 6):
 *   BASE_URL, CHROME_PATH, TEST_USER, TEST_PASSWORD, TEST_PIN, MYSQL_*
 */

const h = require('./lib/playwright-harness');
const { runWorkflow, expectValue } = require('./lib/workflow-session');

const { prepareSheets, openFlowsheet, checkAddAll, ownMeasurements, vaccines } = require('./lib/flowsheet-review');

const NRTF_LABEL = 'Neurological exam: 128Hz tuning fork D1';
const FTLS_LABEL = 'Neurological exam: 10g monofilament';

/**
 * The row's own add link. Its URL starts with ?measurement=<type>; the "Add all overdue"
 * link lists every overdue type after ?demographic_no=, so a plain measurement= match can
 * pick it instead.
 */
function rowAddLink(flowsheet, type) {
  return flowsheet.locator(`a.noborder[onclick*="ViewAddMeasurementData?measurement=${type}"]`).first();
}

async function selectOptions(page, selector) {
  return page.locator(`${selector} option`).evaluateAll((options) => options
    .map((option) => ({ value: option.value, disabled: option.disabled, selected: option.selected })));
}

async function workflow(session) {
  const { sql, patient, provider } = session;
  const templates = ['diab2', 'ASTH', 'hyptension'];
  ownMeasurements(session);
  let chart = await prepareSheets(session, templates);

  await session.step('Queens CDM flowsheet warns about missing and overdue tuning-fork exams', async () => {
    const page = await session.context.newPage();
    const query = new URLSearchParams({ demographic_no: patient, template: 'diab3' });
    await h.gotoApp(page, session.config.baseUrl, `/encounter/oscarMeasurements/ViewTemplateFlowSheet?${query}`);
    await h.assertNotErrorPage(page, 'Queens CDM flowsheet');
    await page.locator('a[onclick*="recomList"]').click();
    h.assert((await page.locator('body').innerText()).includes('A 128Hz tuning fork exam has not been recorded'),
      'Queens CDM flowsheet has no warning for a missing tuning-fork exam');
    sql.execute(`INSERT INTO measurements (type, demographicNo, providerNo, dataField, measuringInstruction,
      comments, dateObserved, dateEntered) VALUES ('NRTF', ${patient}, ${h.sqlString(provider)}, 'Yes', 'Yes/No/NA',
      '', NOW() - INTERVAL 13 MONTH - INTERVAL 1 DAY, NOW() - INTERVAL 13 MONTH - INTERVAL 1 DAY)`);
    await page.reload();
    await h.assertNotErrorPage(page, 'Queens overdue tuning-fork reminder');
    await page.locator('a[onclick*="recomList"]').click();
    h.assert((await page.locator('body').innerText()).includes("A 128Hz tuning fork exam hasn't been recorded in 13 months"),
      'Queens CDM flowsheet has no warning for an overdue tuning-fork exam');
    sql.execute(`DELETE FROM measurements WHERE demographicNo=${patient} AND type='NRTF'`);
    await page.close();
  });

  await session.step('diabetes flowsheet lists monofilament and tuning fork separately; NRTF saves', async () => {
    const flowsheet = await openFlowsheet(session, chart, 'diab2', 'diabetes-flowsheet');
    await checkAddAll(session, flowsheet, 'diab2');
    const text = await flowsheet.locator('body').innerText();
    h.assert(text.includes(FTLS_LABEL), 'the diabetes flowsheet does not label FTLS as the 10g monofilament exam');
    h.assert(text.includes(NRTF_LABEL), 'the diabetes flowsheet has no 128Hz tuning fork (NRTF) row');
    const add = rowAddLink(flowsheet, 'NRTF');
    const entry = await session.popup(flowsheet, add, 'nrtf-entry');
    const opened = await entry.locator('[name="inputType-0"]').inputValue();
    h.assert(opened === 'NRTF', `the flowsheet's NRTF link opened the entry form for ${opened || 'no measurement'}`);
    const options = await selectOptions(entry, '[name="inputValue-0"]');
    const yes = options.find((option) => /^yes$/i.test(option.value));
    h.assert(yes, 'the NRTF entry does not offer the Yes/No/NA choices FTLS uses');
    await entry.locator('[name="inputValue-0"]').selectOption(yes.value);
    await entry.getByRole('button', { name: 'Save', exact: true }).click();
    await expectValue(sql, `SELECT COUNT(*) FROM measurements WHERE demographicNo=${patient} AND type='NRTF'
      AND dataField=${h.sqlString(yes.value)}`, '1', 'the NRTF reading entered from the flowsheet was not saved');
    await flowsheet.close();
  });

  await session.step('OntarioMD hypertension evaluates the available part of a stored partial reading', async () => {
    const incomplete = [['170/', true], ['/105', true], ['125/', false], ['/80', false]];
    for (const [value] of incomplete) {
      // Historical partial readings already exist even though today's entry form validates both components.
      sql.execute(`INSERT INTO measurements (type, demographicNo, providerNo, dataField, measuringInstruction,
        comments, dateObserved, dateEntered) VALUES ('BP', ?, ?, ?, 'sitting position', '',
        CURDATE() - INTERVAL 1 YEAR, NOW())`, [patient, provider, value]);
    }
    const sheet = await openFlowsheet(session, await session.chart(), 'hyptension', 'hypertension-partial-readings');
    await checkAddAll(session, sheet, 'hyptension');
    for (const [value, high] of incomplete) {
      const reading = sheet.locator('.preventionProcedure p').filter({hasText: 'BP: ' + value});
      await reading.waitFor({state: 'visible'});
      h.assert(await reading.evaluate(element => element.style.backgroundColor) === (high ? 'orange' : ''),
        `Unexpected hypertension indication for ${value}`);
    }
    await sheet.close();
  });

  await session.step('OntarioMD hypertension highlights either elevated component after the chart reopens', async () => {
    for (const [value, high] of [['141/80', true], ['120/91', true], ['141/91', true], ['140/90', false]]) {
      chart = await session.chart();
      const sheet = await openFlowsheet(session, chart, 'hyptension', 'hypertension-entry');
      const entry = await session.popup(sheet, rowAddLink(sheet, 'BP'), 'blood-pressure-entry');
      await entry.locator('[name="inputValue-0"]').fill(value);
      await entry.getByRole('button', { name: 'Save', exact: true }).click();
      await expectValue(sql, `SELECT COUNT(*) FROM measurements WHERE demographicNo=${patient} AND type='BP'
        AND dataField=${h.sqlString(value)}`, '1', 'The BP reading was not saved');
      await sheet.close();
      const reopened = await openFlowsheet(session, await session.chart(), 'hyptension', 'hypertension-reopened');
      const reading = reopened.locator('.preventionProcedure p').filter({hasText: 'BP: ' + value});
      await reading.waitFor({state: 'visible'});
      h.assert(await reading.evaluate(element => element.style.backgroundColor) === (high ? 'orange' : ''),
        `Unexpected hypertension indication for ${value}`);
      await reopened.close();
    }
  });

  await session.step('asthma Action Plan offers Provided / Revised / Reviewed and saves one', async () => {
    chart = await session.chart();
    const flowsheet = await openFlowsheet(session, chart, 'ASTH', 'asthma-flowsheet');
    await checkAddAll(session, flowsheet, 'ASTH');
    const add = rowAddLink(flowsheet, 'AACP');
    const entry = await session.popup(flowsheet, add, 'aacp-entry');
    const values = (await selectOptions(entry, '[name="inputValue-0"]')).map((option) => option.value).filter(Boolean);
    h.assert(JSON.stringify(values) === JSON.stringify(['Provided', 'Revised', 'Reviewed']),
      `the Action Plan offers ${JSON.stringify(values)}, expected Provided, Revised, Reviewed`);
    await entry.locator('[name="inputValue-0"]').selectOption('Revised');
    await entry.getByRole('button', { name: 'Save', exact: true }).click();
    await expectValue(sql, `SELECT COUNT(*) FROM measurements WHERE demographicNo=${patient} AND type='AACP'
      AND dataField='Revised'`, '1', 'the Action Plan reading was not saved');
    await flowsheet.close();
  });

  await session.step('the encounter draft includes the findings entered on all three sheets', async () => {
    const note = chart.locator('textarea[name="caseNote_note"]').first();
    await note.waitFor();
    await chart.waitForFunction(() => document.querySelector('textarea[name="caseNote_note"]').value.includes('Revised'));
    const text = await note.inputValue();
    for (const value of ['128Hz', '141/80', '120/91', '141/91', '140/90', 'Action Plan', 'Revised']) {
      h.assert(text.includes(value), `Encounter draft is missing ${value}`);
    }
  });

  await session.step('a flu dose recorded on Diabetes appends once to the current encounter and its stored draft', async () => {
    session.cleanup(() => {
      sql.execute(`DELETE x FROM preventionsExt x JOIN preventions p ON p.id=x.prevention_id
          WHERE p.demographic_no=${patient};
        DELETE FROM preventions WHERE demographic_no=${patient}`);
      h.assert(sql.value('SELECT COUNT(*) FROM preventions WHERE demographic_no=?', [patient]) === '0',
        'Owned prevention was not removed');
    });
    const sheet = await openFlowsheet(session, chart, 'diab2', 'diabetes-vaccination');
    const note = chart.locator('#encMainDiv textarea[name="caseNote_note"]');
    const before = await note.inputValue();
    const day = sql.value('SELECT CURDATE()');
    const dose = await session.popup(sheet, sheet.locator('.headPrevention a[onclick*="ViewAddPreventionData"]')
      .filter({hasText: 'Flu Vaccine'}), 'flu-vaccine');
    await dose.locator('[name="given"][value="given"]').check();
    await dose.locator('#prevDate').fill(day);
    // Local Save only. Do not submit to DHIR.
    await Promise.all([dose.waitForEvent('close'), dose.locator('input[name="action"][value="Save"]').click()]);
    await sheet.locator('.preventionSection').filter({hasText: 'Flu Vaccine'})
      .locator('.preventionProcedure:visible').filter({hasText: day}).waitFor();
    h.assert((await vaccines(sheet)).flu.join() === day, 'Expected one flu dose on the sheet');
    await sheet.reload();
    const line = `Flu Vaccine (Completed) ${day}`;
    const after = await note.inputValue();
    h.assert(after === before + '\n' + line, 'The flu entry was missing, duplicated or changed existing note text');
    await expectValue(sql, `SELECT COUNT(*) FROM casemgmt_tmpsave WHERE demographic_no=? AND provider_no=?
      AND REPLACE(note, CHAR(13), '')=?`, '1', 'The stored draft did not match the visible encounter',
    [patient, provider, after]);
    await sheet.close();
  });

  await session.step('a pre-change Action Plan reading still displays, selected but not choosable', async () => {
    const id = sql.value(`INSERT INTO measurements (type, demographicNo, providerNo, dataField, measuringInstruction,
      dateObserved, dateEntered) VALUES ('AACP', ${patient}, ${h.sqlString(provider)}, 'Yes', 'Yes/No',
      NOW() - INTERVAL 1 YEAR, NOW() - INTERVAL 1 YEAR); SELECT LAST_INSERT_ID()`);
    h.assert(/^[1-9]\d*$/.test(id), 'the legacy Action Plan reading fixture was not created');
    const page = await session.context.newPage();
    const query = new URLSearchParams({ demographic_no: patient, measurement: 'AACP', template: 'ASTH', id });
    await h.gotoApp(page, session.config.baseUrl, `/encounter/oscarMeasurements/ViewAddMeasurementData?${query}`);
    await h.assertNotErrorPage(page, 'Action Plan edit page');
    const options = await selectOptions(page, '[name="inputValue-0"]');
    const legacy = options.find((option) => option.value === 'Yes');
    h.assert(legacy, 'the stored "Yes" reading is not shown on the edit page');
    h.assert(legacy.selected && legacy.disabled, 'the stored "Yes" reading must be selected and disabled');
    h.assert(options.filter((option) => option.selected).length === 1, 'more than one Action Plan option is selected');
    // The legacy value is shown for reference only: the page says so, a saved reading opens
    // read-only with Delete as its only action, and the disabled option is not part of what
    // the form would submit, so it cannot be re-saved as a new reading.
    await page.locator('#legacyValueNote-0').waitFor({ state: 'visible' });
    h.assert(await page.getByRole('button', { name: 'Save', exact: true }).count() === 0,
      'a saved Action Plan reading offers Save; it should open read-only');
    const submitted = await page.locator('#measurementForm').evaluate((form) => {
      const data = new FormData(form);
      return { value: data.get('inputValue-0'), deletes: data.getAll('deleteCheckbox') };
    });
    h.assert(submitted.value === null, `the legacy Action Plan value would be submitted as ${JSON.stringify(submitted.value)}`);
    h.assert(submitted.deletes.length === 1 && submitted.deletes[0] === id,
      'the read-only Action Plan page no longer offers Delete for the stored reading');
    await page.close();
  });
}

if (require.main === module) runWorkflow('omd-flowsheet-conformance', workflow);
module.exports = { workflow };
