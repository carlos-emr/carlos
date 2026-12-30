/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const h = require('./playwright-harness');
const { clickAndAwaitReload } = require('./playwright-ui');

// The chart offers these sheets only when the patient has a corresponding diagnosis.
const triggers = { diab2: '250', ASTH: '493', chf: '428', COPD: '496', hyptension: '401' };

async function prepareSheets(s, templates) {
  const { sql, patient, provider } = s;
  s.cleanup(() => {
    sql.execute('DELETE FROM dxresearch WHERE demographic_no=?', [patient]);
    assert.equal(sql.value('SELECT COUNT(*) FROM dxresearch WHERE demographic_no=?', [patient]), '0');
  });
  sql.transaction(templates.map(template => ({
    query: `INSERT INTO dxresearch (demographic_no,start_date,update_date,status,dxresearch_code,coding_system,providerNo)
      VALUES (?,CURDATE(),NOW(),'A',?,'icd9',?)`,
    parameters: [patient, triggers[template], provider],
  })));
  return s.chart({ navbarTimeout: 65000 });
}

async function openFlowsheet(session, chart, template, label = `${template}-sheet`) {
  const link = chart.locator(`a[onclick*="ViewTemplateFlowSheet"][onclick*="template=${template}'"]`).first();
  await link.waitFor({ state: 'visible' });
  return session.popup(chart, link, label);
}

// A measurement has a section ID. Vaccine rows have no ID and open Preventions separately.
async function checkAddAll(s, sheet, template) {
  const types = await sheet.locator('.preventionSection[id]').evaluateAll(rows => rows.map(row => row.id));
  assert.ok(types.length > 0, `${template} has no measurements`);
  const entry = await s.popup(sheet, sheet.locator('a[onclick*="createAddAll"]'), `${template}-add-all`);
  await entry.locator('[name="inputValue-0"]').waitFor();
  const dated = await entry.locator('[name^="inputType-"]').evaluateAll(inputs => inputs.filter(input => {
    const index = input.name.slice('inputType-'.length);
    const value = input.form.elements.namedItem('inputValue-' + index);
    const date = input.form.elements.namedItem('date-' + index);
    return value && !value.disabled && date && !date.disabled && date.value;
  }).map(input => input.value));
  assert.deepEqual(dated.sort(), types.sort(), `${template} Add All must provide a dated input for each measurement`);
  await entry.close();
}

function ownMeasurements(s) {
  s.cleanup(() => {
    s.sql.execute('DELETE FROM measurements WHERE demographicNo=?', [s.patient]);
    assert.equal(s.sql.value('SELECT COUNT(*) FROM measurements WHERE demographicNo=?', [s.patient]), '0');
  });
}

// Relative dates keep both the latest A1C and the annual Flu shot current. Use the database's
// calendar day throughout the run, even if the browser and server are in different time zones.
function seedHistory(s) {
  const { sql, patient, provider } = s;
  ownMeasurements(s);
  s.cleanup(() => {
    sql.execute('DELETE FROM preventions WHERE demographic_no=?', [patient]);
    assert.equal(sql.value('SELECT COUNT(*) FROM preventions WHERE demographic_no=?', [patient]), '0');
  });
  const today = Date.parse(sql.value('SELECT CURDATE()'));
  const ago = days => new Date(today - days * 86400000).toISOString().slice(0, 10);
  const dates = [7, 8, 9, 10].map(ago);
  const a1c = ['6.4', '8.3', '6.2', '7.6'].map((value, i) => [value, dates[i]]);
  const flu = [8, 373, 738, 1103].map(ago);
  const pneumo = [dates[3]];
  const times = ['14:27', '13:30', '11:01', '00:00'];
  sql.transaction([
    ...a1c.map(([value, date], i) => ({
      query: `INSERT INTO measurements (type,demographicNo,providerNo,dataField,measuringInstruction,
        comments,dateObserved,dateEntered) VALUES ('A1C',?,?,?,'','',?,NOW())`,
      parameters: [patient, provider, value, `${date} ${times[i]}:00`],
    })),
    ...[...flu, ...pneumo].map(date => ({
      query: `INSERT INTO preventions (demographic_no,creation_date,prevention_date,provider_no,
        prevention_type,deleted,refused,never,lastUpdateDate) VALUES (?,NOW(),?,?,?,'0','0','0',NOW())`,
      parameters: [patient, date, provider, flu.includes(date) ? 'Flu' : 'Pneumovax'],
    })),
  ]);
  assert.deepEqual(sql.rows(`SELECT dataField, DATE_FORMAT(dateObserved,'%Y-%m-%d %H:%i')
    FROM measurements WHERE demographicNo=? AND type='A1C' ORDER BY dateObserved DESC`, [patient]),
  a1c.map(([value, date], i) => [value, `${date} ${times[i]}`]));
  return { dates, a1c, flu, pneumo };
}

async function applyLimits(page, { count = '', start = '', end = '' }) {
  await page.locator('#numEle').fill(String(count));
  await page.locator('#flowsheetStartDate').fill(start);
  await page.locator('#flowsheetEndDate').fill(end);
  await clickAndAwaitReload(page, page.getByRole('button', { name: 'go', exact: true }));
  await h.assertNotErrorPage(page, 'apply flowsheet limits');
  const query = new URL(page.url()).searchParams;
  assert.deepEqual(['numEle', 'sdate', 'edate'].map(key => query.get(key) || ''), [String(count), start, end]);
}

// Keep the visible value/date pairs in display order. Hidden rows are still present in the DOM.
async function readings(page) {
  const rows = await page.locator('#A1C .preventionProcedure:visible').allInnerTexts();
  return rows.map(text => {
    const match = text.match(/A1C:\s*([\d.]+)\s+(\d{4}-\d{2}-\d{2})/);
    assert.ok(match, 'An A1C reading is missing its value or observation date');
    return match.slice(1);
  });
}

async function vaccines(page) {
  async function dates(label) {
    const section = page.locator('.preventionSection').filter({
      has: page.locator('.headPrevention').getByText(label, { exact: true }),
    });
    const rows = await section.locator('.preventionProcedure:visible').allInnerTexts();
    return rows.map(text => {
      const match = text.match(/Date:\s*(\d{4}-\d{2}-\d{2})/);
      assert.ok(match, `${label} is missing a date`);
      return match[1];
    });
  }
  return { flu: await dates('Flu Vaccine'), pneumo: await dates('Pneumococcal vaccine') };
}

module.exports = { prepareSheets, openFlowsheet, checkAddAll, ownMeasurements, seedHistory, applyLimits, readings, vaccines };
