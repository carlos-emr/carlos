#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * Clinical Reports lifecycle, error handling, POST history delete, and CSV/XLSX formula guard (#6180, #6362).
 *
 * Verifies against the live server:
 * 1. Plain open of `/RunClinicalReport` renders the form cleanly without error or unknown-report alert.
 * 2. Submitting an unknown numerator/denominator ID renders `.clinical-report-unknown[role="alert"]`.
 * 3. Evaluating a real report with zero `showfields` checkboxes checked succeeds with default columns.
 * 4. Evaluating with a patient carrying a spreadsheet-formula prefix (`=SUM(1+1)`):
 *    - CSV export (`getCSV`) guards the formula cell with a leading tab (`\t=SUM(1+1)`),
 *    - XLSX export (`getXLS`) returns a valid workbook with the guard tab stripped back to `=SUM(1+1)`.
 * 5. `GET /report/RemoveClinicalReport?clear=yes` is refused HTTP 405, while clicking the POST `Del`
 *    control removes the entry from the session history sidebar cleanly.
 * 6. A shipped SQL numerator ("Has A1C") and a shipped provider denominator ("Active Patients enrolled
 *    to practice") count the patient who meets them. Both quote their placeholder ('${demographic_no}',
 *    '${provider_no}'); bound as the text '?', every SQL clinical report counted 0 (#6942).
 * 7. Six people who evaluate a report over every active patient at the same moment all get it, with
 *    the same counts. That is more people than the server has report sessions (db_report_max_active),
 *    so some of their queries have to wait in line for one (#7625).
 */
const { execFileSync } = require('node:child_process');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const h = require('./lib/playwright-harness');
const { resultTable } = require('./lib/results-table');
const ui = require('./lib/playwright-ui');
const { urlFor } = require('./lib/authz-read-probe');
const { sessionToken } = require('./lib/mutation-replay');
const { runWorkflow } = require('./lib/workflow-session');

async function workflow(s) {
  const { sql, marker, patient } = s;
  const formulaFirstName = `=SUM(1+1) ${marker}`;
  // demographicSets.set_name is varchar(20).
  const setName = `S${marker.slice(-15)}`;

  s.cleanup(() => {
    sql.execute('DELETE FROM demographicSets WHERE set_name=? AND demographic_no=?', [setName, Number(patient)]);
    h.assert(sql.value('SELECT COUNT(*) FROM demographicSets WHERE set_name=?', [setName]) === '0',
      'Owned demographicSets row was not removed');
  });

  // Give our owned patient a formula-prefixed first name and add them to an owned demographic set
  // so Clinical Reports evaluates our exact 1-patient cohort cleanly and deterministically.
  sql.execute('UPDATE demographic SET first_name=? WHERE demographic_no=? AND last_name=?',
    [formulaFirstName, Number(patient), marker]);
  sql.execute(
    'INSERT INTO demographicSets (set_name,demographic_no,archive,eligibility) VALUES (?,?,?,?)',
    [setName, Number(patient), '0', '0'],
  );

  const page = await s.context.newPage();
  h.wireStrictPage(page, 'clinical-reports', s.recorder);

  try {
    let patientSetDenomValue;
    let firstNumeratorValue;

    await s.step('plain open of Clinical Reports renders cleanly without unknown-report alert', async () => {
      const resp = await page.goto(urlFor(s.config, '/RunClinicalReport'), { waitUntil: 'domcontentloaded' });
      h.assert(resp.status() === 200, `Clinical Reports returned HTTP ${resp.status()}`);
      await h.assertNotErrorPage(page, 'Clinical Reports plain open');
      h.assert(await page.locator('.clinical-report-unknown').count() === 0,
        'Plain open unexpectedly showed the unknown-report alert');
      const denomOptions = await page.locator('#denominator option').evaluateAll(opts =>
        opts.map(opt => ({ value: opt.value, text: opt.textContent.trim() })));
      const setDenom = denomOptions.find(opt => /patient\s*set/i.test(opt.text))
        || denomOptions.find(opt => /set/i.test(opt.text));
      h.assert(setDenom, `Could not find Patient Set denominator in Clinical Reports: ${JSON.stringify(denomOptions)}`);
      patientSetDenomValue = setDenom.value;
      const numerOptions = await page.locator('#numerator option').evaluateAll(opts =>
        opts.map(opt => ({ value: opt.value, text: opt.textContent.trim() })));
      h.assert(numerOptions.length > 0, 'Clinical Reports has no numerator options');
      firstNumeratorValue = numerOptions[0].value;
    });

    await s.step('submitting an unknown numerator or denominator renders the unknown-report alert', async () => {
      const token = await sessionToken(page, s.config.baseUrl);
      const cases = [
        { label: 'unknown denominator', params: { denominator: 'NO_SUCH_DENOMINATOR_6180', numerator: firstNumeratorValue } },
        {
          label: 'unknown numerator',
          params: {
            denominator: patientSetDenomValue,
            denominator_patientSet: setName,
            numerator: 'NO_SUCH_NUMERATOR_6180',
          },
        },
      ];
      for (const tc of cases) {
        const resp = await s.context.request.post(urlFor(s.config, '/RunClinicalReport'), {
          headers: {
            'Content-Type': 'application/x-www-form-urlencoded',
            Origin: s.config.baseUrl.origin,
            Referer: page.url(),
            'X-Requested-With': 'XMLHttpRequest',
            'CSRF-TOKEN': token,
          },
          data: new URLSearchParams(tc.params).toString(),
        });
        try {
          h.assert(resp.status() === 200, `${tc.label} returned HTTP ${resp.status()}`);
          const html = await resp.text();
          h.assert(html.includes('clinical-report-unknown') && html.includes('role="alert"'),
            `${tc.label} submission did not render .clinical-report-unknown alert`);
        } finally {
          await resp.dispose();
        }
      }
    });

    await s.step('evaluating with zero showfields checkboxes checked succeeds without error', async () => {
      await page.locator('#numerator').selectOption(firstNumeratorValue);
      await page.locator('#denominator').selectOption(patientSetDenomValue);
      await page.locator(`input[name="denominator_patientSet"][value="${setName}"]`).check();
      await page.locator('#includeNonPositiveResults').check();
      const boxes = page.locator('input[type="checkbox"][name="showfields"]');
      const count = await boxes.count();
      h.assert(count >= 2, 'Expected showfields checkboxes on Clinical Reports');
      for (let i = 0; i < count; i++) {
        await boxes.nth(i).uncheck();
      }
      await ui.clickAndAwaitReload(page, page.locator('form[action$="/RunClinicalReport"] input[type="submit"]'),
        { label: 'evaluate with zero showfields', timeout: 20000 });
      await h.assertNotErrorPage(page, 'Clinical Reports zero showfields');
      h.assert(await page.locator('#results_table').count() === 1,
        'Zero-showfields evaluation did not render results table');
      h.assert(await page.locator('#results_table tbody tr, #results_table tr').count() >= 2,
        'Zero-showfields evaluation returned no patient row for owned set');
    });

    await s.step('a shipped SQL numerator and provider denominator count the patient who meets them (#6942)', async () => {
      // A provider no active patient is enrolled to, so the denominator holds only the owned patient.
      const listedProviders = await page.locator('#denominator_provider_no option').evaluateAll(opts =>
        opts.map(opt => opt.value).filter(value => /^[0-9A-Za-z]+$/.test(value)));
      h.assert(listedProviders.length > 0, 'Clinical Reports lists no provider for the provider denominators');
      const enrolledTo = listedProviders.find(providerNo => sql.value(
        "SELECT COUNT(*) FROM demographic WHERE roster_enrolled_to=? AND patient_status='AC'", [providerNo]) === '0');
      h.assert(enrolledTo, 'Every listed provider already has enrolled active patients');
      // The owned patient (removed at cleanup) is enrolled to that provider; its A1C reading is owned too.
      s.cleanup(() => {
        sql.execute('DELETE FROM measurements WHERE demographicNo=? AND type=? AND measuringInstruction=?',
          [Number(patient), 'A1C', marker]);
        h.assert(sql.value('SELECT COUNT(*) FROM measurements WHERE demographicNo=?', [Number(patient)]) === '0',
          'Owned A1C reading was not removed');
      });
      sql.execute('UPDATE demographic SET roster_enrolled_to=? WHERE demographic_no=? AND last_name=?',
        [enrolledTo, Number(patient), marker]);
      sql.execute(`INSERT INTO measurements (type, demographicNo, providerNo, dataField, measuringInstruction,
          comments, dateObserved, dateEntered) VALUES ('A1C', ?, ?, '7.1', ?, '', NOW(), NOW())`,
      [Number(patient), s.provider, marker]);

      const hasA1c = 'omd1';
      h.assert(await page.locator(`#numerator option[value="${hasA1c}"]`).count() === 1,
        'Clinical Reports does not list the shipped "Has A1C" numerator');
      const cases = [
        { label: 'patient set', denominator: patientSetDenomValue,
          choose: () => page.locator(`input[name="denominator_patientSet"][value="${setName}"]`).check() },
        { label: 'enrolled to practice', denominator: 'ActPatbyE',
          choose: () => page.locator('#denominator_provider_no').selectOption(enrolledTo) },
      ];
      for (const tc of cases) {
        await page.locator('#numerator').selectOption(hasA1c);
        await page.locator('#denominator').selectOption(tc.denominator);
        await tc.choose();
        // Only patients the numerator counts are listed, by last name (the step before leaves every
        // showfields box unchecked, which lists only the demographic number).
        await page.locator('#includeNonPositiveResults').uncheck();
        await page.locator('input[type="checkbox"][name="showfields"][value="lastName"]').check();
        await ui.clickAndAwaitReload(page, page.locator('form[action$="/RunClinicalReport"] input[type="submit"]'),
          { label: `evaluate Has A1C over ${tc.label}`, timeout: 20000 });
        await h.assertNotErrorPage(page, `Clinical Reports Has A1C over ${tc.label}`);
        const summary = await page.locator('h3:has-text("Results") + ul').innerText();
        const numerator = /Numerator:\s*(\d+)/.exec(summary);
        const denominator = /Denominator:\s*(\d+)/.exec(summary);
        h.assert(numerator && denominator, `Clinical Reports showed no counts over ${tc.label}`);
        h.assert(numerator[1] === '1' && denominator[1] === '1',
          `Has A1C over ${tc.label} counted ${numerator[1]} of ${denominator[1]}, expected 1 of 1`);
        h.assert((await page.locator('#results_table').innerText()).includes(marker),
          `Has A1C over ${tc.label} did not list the owned patient`);
      }
    });

    await s.step('six people evaluating a report over every active patient at once all get it (#7625)', async () => {
      const people = [];
      try {
        for (let i = 0; i < 6; i++) {
          const context = await h.newContext(s.context.browser(), s.config);
          people.push({ context });
          const schedule = await h.login(context, s.config, s.recorder);
          people[i].referer = schedule.url();
          people[i].token = await sessionToken(schedule, s.config.baseUrl);
        }
        const counts = await Promise.all(people.map(async ({ context, referer, token }, i) => {
          const resp = await context.request.post(urlFor(s.config, '/RunClinicalReport'), {
            headers: {
              'Content-Type': 'application/x-www-form-urlencoded',
              Origin: s.config.baseUrl.origin,
              Referer: referer,
              'X-Requested-With': 'XMLHttpRequest',
              'CSRF-TOKEN': token,
            },
            data: new URLSearchParams({ numerator: 'omd1', denominator: 'ActPat' }).toString(),
            timeout: 120000,
          });
          try {
            h.assert(resp.status() === 200, `Person ${i + 1} of 6 got HTTP ${resp.status()} instead of the report`);
            const html = await resp.text();
            const numerator = /Numerator:\D*(\d+)/.exec(html);
            const denominator = /Denominator:\D*(\d+)/.exec(html);
            h.assert(numerator && denominator, `Person ${i + 1} of 6 got a page without the report's counts`);
            return `${numerator[1]} of ${denominator[1]}`;
          } finally {
            await resp.dispose();
          }
        }));
        h.assert(Number(counts[0].split(' of ')[1]) > 0, 'No active patient to evaluate the report over');
        h.assert(new Set(counts).size === 1, `The six people got different counts: ${counts.join(', ')}`);
      } finally {
        for (const { context } of people) await context.close();
      }
    });

    await s.step('evaluating with formula-prefixed patient guards CSV cell and strips guard tab in XLSX', async () => {
      await page.locator('#numerator').selectOption(firstNumeratorValue);
      await page.locator('#denominator').selectOption(patientSetDenomValue);
      await page.locator(`input[name="denominator_patientSet"][value="${setName}"]`).check();
      await page.locator('#includeNonPositiveResults').check();
      await page.locator('input[type="checkbox"][name="showfields"][value="lastName"]').check();
      await page.locator('input[type="checkbox"][name="showfields"][value="firstName"]').check();
      await ui.clickAndAwaitReload(page, page.locator('form[action$="/RunClinicalReport"] input[type="submit"]'),
        { label: 'evaluate with formula-prefixed patient', timeout: 20000 });
      await h.assertNotErrorPage(page, 'Clinical Reports formula evaluation');
      const tableText = await page.locator('#results_table').innerText();
      h.assert(tableText.includes(marker) && tableText.includes(formulaFirstName),
        'Results table did not include the owned formula-prefixed patient');

      // Sort each heading group before downloading the server's original export.
      const results = await resultTable(page);
      const original = await results.locator('tbody tr').evaluateAll(rows => rows.map(row => [row.innerText, row.matches('.red')]));
      for (const name of ['First Name', 'Demographic #']) {
        const sort = results.getByRole('button', { name, exact: true });
        await sort.click();
        h.assert(await results.locator('th[aria-sort="ascending"]').innerText() === name, `Missing sort on ${name}`);
        await sort.press('Enter');
        h.assert(await results.locator('th[aria-sort="descending"]').innerText() === name, `Missing reverse sort on ${name}`);
      }
      const sorted = await results.locator('tbody tr').evaluateAll(rows => rows.map(row => [row.innerText, row.matches('.red')]));
      h.assert(original.length === 1 && JSON.stringify(sorted) === JSON.stringify(original), 'Sorting changed the owned result');

      const exportForm = page.locator('form[action$="/report/ViewClinicalExport"]');
      const formMethod = (await exportForm.getAttribute('method') || '').toLowerCase();
      h.assert(formMethod === 'post', `Expected Clinical Reports export form method="post", got ${formMethod}`);
      const exportToken = await exportForm.locator('input[name="exportToken"]').inputValue();
      h.assert(/^[0-9a-f]{64}$/.test(exportToken), `Missing or malformed exportToken in Clinical Reports form: ${exportToken}`);

      const csrfToken = await sessionToken(page, s.config.baseUrl);
      const exportHeaders = {
        'Content-Type': 'application/x-www-form-urlencoded',
        Origin: s.config.baseUrl.origin,
        Referer: page.url(),
      };
      // A non-AJAX POST carries its CSRF token in the body, as the export form's own submission does;
      // CSRFGuard reads the CSRF-TOKEN header only from requests marked X-Requested-With.

      const noTokenResp = await s.context.request.post(urlFor(s.config, '/report/ViewClinicalExport'), {
        headers: exportHeaders,
        data: new URLSearchParams({ getCSV: 'Export to CSV', 'CSRF-TOKEN': csrfToken }).toString(),
      });
      try {
        h.assert(noTokenResp.status() === 400, `Tokenless CSV export returned HTTP ${noTokenResp.status()} instead of 400`);
      } finally {
        await noTokenResp.dispose();
      }

      const csvResp = await s.context.request.post(urlFor(s.config, '/report/ViewClinicalExport'), {
        headers: exportHeaders,
        data: new URLSearchParams({ getCSV: 'Export to CSV', exportToken, 'CSRF-TOKEN': csrfToken }).toString(),
      });
      let csvText;
      try {
        h.assert(csvResp.status() === 200, `CSV export returned HTTP ${csvResp.status()}`);
        csvText = await csvResp.text();
      } finally {
        await csvResp.dispose();
      }
      h.assert(csvText.includes(`\t${formulaFirstName}`),
        `CSV export did not guard formula cell with leading tab: ${csvText.slice(0, 300)}`);

      const xlsResp = await s.context.request.post(urlFor(s.config, '/report/ViewClinicalExport'), {
        headers: exportHeaders,
        data: new URLSearchParams({ getXLS: 'Export to XLS', exportToken, 'CSRF-TOKEN': csrfToken }).toString(),
      });
      let xlsBytes;
      try {
        h.assert(xlsResp.status() === 200, `XLSX export returned HTTP ${xlsResp.status()}`);
        h.assert(/spreadsheetml/i.test(xlsResp.headers()['content-type'] || ''),
          `XLSX export returned unexpected Content-Type: ${xlsResp.headers()['content-type']}`);
        xlsBytes = await xlsResp.body();
      } finally {
        await xlsResp.dispose();
      }

      const tmpXlsx = path.join(os.tmpdir(), `${marker}-clinical.xlsx`);
      try {
        fs.writeFileSync(tmpXlsx, xlsBytes);
        const xmlDump = execFileSync('python3', ['-c', `
import sys, zipfile
with zipfile.ZipFile(sys.argv[1]) as zf:
    for name in zf.namelist():
        if name.endswith('.xml'):
            sys.stdout.write(zf.read(name).decode('utf-8', 'replace'))
`, tmpXlsx], { encoding: 'utf8', timeout: 10000 });
        h.assert(xmlDump.includes(formulaFirstName), 'XLSX workbook omitted the formula-prefixed patient text');
        h.assert(!xmlDump.includes(`\t${formulaFirstName}`),
          'XLSX workbook retained the CSV guard tab instead of stripping it');
      } finally {
        fs.rmSync(tmpXlsx, { force: true });
      }
    });

    await s.step('GET RemoveClinicalReport is refused 405 while POST Del removes the history item', async () => {
      const getResp = await s.context.request.get(urlFor(s.config, '/report/RemoveClinicalReport?clear=yes'),
        { maxRedirects: 0 });
      try {
        h.assert(getResp.status() === 405,
          `GET /report/RemoveClinicalReport returned HTTP ${getResp.status()} instead of 405`);
      } finally {
        await getResp.dispose();
      }

      const historyForms = page.locator('form[action$="/report/RemoveClinicalReport"]:has(input[name="key"])');
      const beforeCount = await historyForms.count();
      h.assert(beforeCount >= 1, 'Expected at least one report history entry with a POST Del form');
      await ui.clickAndAwaitReload(page, historyForms.first().locator('a'),
        { label: 'delete clinical report from history via POST', timeout: 20000 });
      await h.assertNotErrorPage(page, 'Clinical Reports after POST Del');
      const afterCount = await historyForms.count();
      h.assert(afterCount === beforeCount - 1,
        `POST Del did not remove one history item (before=${beforeCount}, after=${afterCount})`);
    });
  } finally {
    await page.close();
  }
}

if (require.main === module) {
  runWorkflow('clinical-reports', workflow, { openPatient: true, openMaster: false });
}
module.exports = { workflow };
