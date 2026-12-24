#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const h = require('./lib/playwright-harness');
const {runWorkflow} = require('./lib/workflow-session');

const FORMS = [
  ['formannual', 'formAnnual', 'F'],
  ['formannual', 'formAnnual', 'M'],
  ['formannualV2', 'formAnnualV2', 'F'],
  ['formannualV2', 'formAnnualV2', 'M'],
  ['formmmse', 'formMMSE', 'F'],
  ['formperimenopausal', 'formPeriMenopausal', 'F'],
  ['formimmunallergy', 'formImmunAllergy', 'F'],
];

async function checkName(page, route, surname, given) {
  const fullName = `${surname}, ${given}`;
  if (route === 'formimmunallergy') {
    for (const [field, name] of [['c_surname', surname], ['c_givenName', given]]) {
      h.assert(await page.locator(`input[name="${field}"]`).inputValue() === name, `${field} changed`);
    }
    const heading = page.locator('th').filter({hasText: surname});
    h.assert((await heading.innerText()).replace(/\s+/g, ' ').includes(fullName), 'Heading changed the patient name');
  } else {
    const input = page.locator('input[name="pName"]');
    h.assert(await input.inputValue() === fullName, 'The patient name field changed');
    if (await input.getAttribute('type') === 'hidden') {
      h.assert((await input.locator('..').innerText()).includes(fullName), 'The visible patient name changed');
    }
  }
  h.assert(await page.locator('pw-name, x').count() === 0, 'Name characters became a document element');
}

async function workflow(s) {
  const {sql, patient, provider, marker, config, context} = s;
  // Each chart name can occupy 50 characters. Exercise the full combined
  // field and put punctuation at the end so truncation cannot pass.
  const surname = marker.padEnd(44, 'a') + "'&\"<x>";
  const given = "R'<pw-name> &\"".padEnd(50, 'b');
  const fullName = `${surname}, ${given}`;
  for (const table of new Set(FORMS.map(([, table]) => table))) {
    s.cleanup(() => {
      sql.execute(`DELETE FROM ${table} WHERE demographic_no=?`, [patient]);
      h.assert(sql.value(`SELECT COUNT(*) FROM ${table} WHERE demographic_no=?`, [patient]) === '0',
        `Saved ${table} rows survived cleanup`);
    });
  }
  try {
    sql.execute('UPDATE demographic SET last_name=?, first_name=? WHERE demographic_no=? AND last_name=?',
      [surname, given, patient, marker]);
    for (const [route, table, sex] of FORMS) {
      await s.step(`${route} (${sex}) opens, saves and reopens the literal patient name`, async () => {
        sql.execute('UPDATE demographic SET sex=? WHERE demographic_no=? AND last_name=?', [sex, patient, surname]);
        const query = new URLSearchParams({demographic_no:patient, provNo:provider, formId:'0', parentAjaxId:'forms'});
        const page = await context.newPage();
        await h.gotoApp(page, config.baseUrl, `/form/${route}?${query}`);
        await checkName(page, route, surname, given);
        const age = route === 'formimmunallergy' ? null : await page.locator('input[name="age"]').inputValue();
        if (age !== null) h.assert(age.length > 3, 'Expected the complete age with its unit');
        const before = Number(sql.value(`SELECT COUNT(*) FROM ${table} WHERE demographic_no=?`, [patient]));
        const [saved] = await Promise.all([
          page.waitForResponse(r => r.request().method() === 'POST' && new URL(r.url()).pathname.endsWith('/form/formname')),
          h.withExpectedDialogs(page, () => page.getByRole('button', {name:'Save', exact:true}).first().click()),
        ]);
        h.assert(saved.status() === 302, `Form save returned ${saved.status()}`);
        await page.waitForURL(url => url.pathname.endsWith('/form/forwardname'), {waitUntil:'domcontentloaded'});
        const fields = route === 'formimmunallergy' ? 'c_surname, c_givenName' : 'pName, age';
        const rows = sql.rows(`SELECT ID, ${fields} FROM ${table} WHERE demographic_no=? ORDER BY ID`, [patient]);
        h.assert(rows.length === before + 1, 'Save must add exactly one form');
        const [id, ...stored] = rows.at(-1);
        h.assert(JSON.stringify(stored) === JSON.stringify(route === 'formimmunallergy' ? [surname, given] : [fullName, age]),
          'Saved patient name or age differs from the chart');
        await page.close();
        query.set('formId', id);
        const reopened = await context.newPage();
        await h.gotoApp(reopened, config.baseUrl, `/form/${route}?${query}`);
        await checkName(reopened, route, surname, given);
        if (age !== null) {
          h.assert(await reopened.locator('input[name="age"]').inputValue() === age, 'The saved age changed on reopen');
        }
        await reopened.close();
      });
    }
  } finally {
    // The harness verifies the original, unique surname before releasing the synthetic patient's rows.
    sql.execute('UPDATE demographic SET last_name=? WHERE demographic_no=? AND last_name=?', [marker, patient, surname]);
  }
}

if (require.main === module) runWorkflow('legacy-form-patient-name', workflow, {openMaster:false});
