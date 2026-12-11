#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
/*
 * As-of date inclusivity of the Prevention Report (wave 6, boundary values, Part 2).
 * User path: Schedule > Report > Preventions report (prevention/PreventionReport) > patient set, prevention type,
 * As Of date > Run Report.
 * Asserts: with a fixed as-of date inside the flu season, a prevention given the day before the as-of date and one
 * given ON the as-of date are both counted ("Up to date"), and a prevention dated the day after is still in the future
 * ("No Info"). The report is run for that fixed date, not for today, so the result does not depend on when it runs.
 * Fixtures: three synthetic patients aged over 65 (surname = run marker + index) with Flu, MAM, PAP and FOBT preventions each, and one
 * saved patient query naming them; cleanup removes the preventions, the query and the patients and asserts none remain.
 * Implements the wave-6 "boundary values" pattern, Part 2 (prevention reports, end-date inclusivity).
 */
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { runWorkflow } = require('./lib/workflow-session');

const AS_OF = '2026-10-15';
const TYPES = [{ report: 'Flu', stored: 'Flu' }, { report: 'Mammogram', stored: 'MAM' },
  { report: 'PAP', stored: 'PAP' }, { report: 'FOBT', stored: 'FOBT' }];
const DAYS = { before: '2026-10-14', on: AS_OF, after: '2026-10-16' };

async function workflow(s) {
  const { sql, marker, provider } = s;
  const q = h.sqlString;
  const ids = {};
  const queryName = `${marker} boundary`;
  s.cleanup(() => {
    sql.execute(`DELETE FROM demographicQueryFavourites WHERE queryName=${q(queryName)}`);
    const list = sql.rows(`SELECT demographic_no FROM demographic WHERE last_name LIKE ${q(`${marker}-P%`)}`).map(row => row[0]);
    list.forEach(id => h.assert(/^[1-9]\d*$/.test(id), 'Owned patient id is invalid'));
    if (list.length) {
      sql.execute(`DELETE FROM preventionsExt WHERE prevention_id IN (SELECT id FROM preventions WHERE demographic_no IN (${list.join(',')}));
        DELETE FROM preventions WHERE demographic_no IN (${list.join(',')});
        DELETE FROM demographic WHERE demographic_no IN (${list.join(',')}) AND last_name LIKE ${q(`${marker}-P%`)}`);
    }
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM demographic WHERE last_name LIKE ${q(`${marker}-P%`)})
      + (SELECT COUNT(*) FROM demographicQueryFavourites WHERE queryName=${q(queryName)})`) === '0', 'Owned prevention fixtures were not removed');
  });
  for (const [name, date] of Object.entries(DAYS)) {
    // demographic.last_name is varchar(30) and the marker is 23 characters: `${marker}-P` plus the whole key "before" is 31,
    // which a strict sql_mode rejects (error 1406). Five characters of the key keep the three surnames distinct.
    const id = sql.value(`INSERT INTO demographic (last_name,first_name,year_of_birth,month_of_birth,date_of_birth,sex,patient_status,provider_no,hc_type,province,roster_status,hin,lastUpdateDate)
      VALUES (${q(`${marker}-P${name.slice(0, 5)}`)},'Prev','1950','06','15','F','AC',${q(provider)},'ON','ON','NR','',NOW()); SELECT LAST_INSERT_ID()`);
    h.assert(/^[1-9]\d*$/.test(id), `Patient fixture ${name} was not created`);
    ids[name] = id;
    for (const type of TYPES) {
      sql.execute(`INSERT INTO preventions (demographic_no,creation_date,prevention_date,provider_no,provider_name,prevention_type,deleted,refused,never,lastUpdateDate)
        VALUES (${id},NOW(),${q(`${date} 09:00:00`)},${q(provider)},'Fixture',${q(type.stored)},'0','0','0',NOW())`);
    }
  }
  sql.execute(`INSERT INTO demographicQueryFavourites (queryName, archived, demoIds, selects)
    VALUES (${q(queryName)}, '1', ${q(Object.values(ids).join(','))}, '<root><item value="demographic_no"/></root>')`);
  const favourite = sql.value(`SELECT favId FROM demographicQueryFavourites WHERE queryName=${q(queryName)}`);
  h.assert(/^[1-9]\d*$/.test(favourite), 'The saved-query fixture was not created');

  const { page: index } = await ui.clickOpensPopupOrNavigates(s.schedule,
    s.schedule.locator("a[onclick*='/report/ViewReportindex'], a[href*='/report/ViewReportindex']").first(),
    { context: s.context, recorder: s.recorder, label: 'report-index', timeout: 30000 });
  const { page: report } = await ui.clickOpensPopupOrNavigates(index, index.locator("a[href*='/prevention/PreventionReport']").first(),
    { context: s.context, recorder: s.recorder, label: 'prevention-report', timeout: 30000 });
  await report.locator('select#patientSet').waitFor({ state: 'visible', timeout: 30000 });

  async function runReport(type) {
    await report.locator('select#patientSet').selectOption(favourite);
    await report.locator('select#prevention').selectOption(type);
    await report.locator('#asofDate').fill(AS_OF);
    await Promise.all([
      report.waitForNavigation({ waitUntil: 'networkidle', timeout: 45000 }),
      report.locator('input[type="submit"]').first().click(),
    ]);
    await h.assertNotErrorPage(report, 'prevention report');
  }

  for (const type of TYPES) {
    await s.step(`the ${type.report} report as of ${AS_OF} includes the before/on dates in its states and total, excluding the next day`, async () => {
      await runReport(type.report);
      const state = {};
      for (const [name, id] of Object.entries(ids)) {
        const row = report.locator('#preventionTable tbody tr').filter({ has: report.locator(`a[onclick*="demographic_no=${id}"]`) }).first();
        h.assert(await row.count() > 0, `The report did not list the ${name} fixture patient`);
        state[name] = (await row.locator('span.badge').first().innerText()).trim();
      }
      h.assert(state.before === 'Up to date', `A prevention given the day before the as-of date is "${state.before}", expected "Up to date"`);
      h.assert(state.after === 'No Info', `A prevention dated after the as-of date is "${state.after}", expected "No Info"`);
      h.assert(state.on === 'Up to date', `A prevention given ON the as-of date is "${state.on}", expected "Up to date"`);
      const summary = await report.locator('form[name="frmBatchBill"] > div').first().innerText();
      h.assert(/Up to Date:\s*2\s*=/.test(summary), `${type.report} must count both before/on records in its up-to-date total`);
    });
  }
  // Reuse the same isolated query. The other three reports above keep their original cohort.
  for (const [id, type, date, status] of [
    [ids.before, 'Inf', AS_OF, '2'], [ids.after, 'Inf', DAYS.before, '2'],
    [ids.before, 'DTaP-IPV', '1951-01-05', '1'], [ids.before, 'DTaP-IPV-Hib', '1951-01-05', '0'],
    [ids.before, 'MMR', '1951-06-15', '0'], [ids.before, 'MMR-Var', '1951-08-01', '2'],
    [ids.after, 'MMR', DAYS.before, '2'],
  ]) {
    sql.execute(`INSERT INTO preventions
      (demographic_no,creation_date,prevention_date,provider_no,provider_name,prevention_type,deleted,refused,never,lastUpdateDate)
      VALUES (?,NOW(),?,?,'Fixture',?,'0',?,'0',NOW())`, [id, date, provider, type, status]);
  }
  for (const type of ['Flu', 'ChildImmunizations']) {
    await s.step(`${type} withholds eligibility and cohort totals while preserving documented doses`, async () => {
      await runReport(type);
      h.assert(await report.getByRole('alert').filter({hasText:'Eligibility totals and coverage rates are withheld'}).isVisible(),
        'Report did not disclose the pending eligibility decision');
      const summary = await report.locator('form[name="frmBatchBill"] > div').first().innerText();
      h.assert(!summary.includes('%'), 'Report published a coverage rate with unresolved eligibility');
      for (const [id, doses] of [[ids.before, '2'], [ids.after, '0']]) {
        const row = report.locator('#preventionTable tbody tr').filter({has: report.getByRole('link', {name:id, exact:true})});
        h.assert(await row.locator('span.badge').innerText() === 'Eligibility requires review', 'Unclassified event acquired a report outcome');
        if (type === 'ChildImmunizations') {
          h.assert(await row.locator('td').filter({has: report.locator('span.badge')}).locator('xpath=following-sibling::td[1]').innerText() === doses,
            'Shot count includes a non-administered event or loses an administered dose');
        }
      }
      if (type === 'Flu') {
        const control = report.locator('#preventionTable tbody tr').filter({has: report.getByRole('link', {name:ids.on, exact:true})});
        h.assert(await control.locator('span.badge').innerText() === 'Up to date', 'The unaffected patient lost a documented dose');
      }
    });
  }
}

if (require.main === module) runWorkflow('boundary-date-prevention-report', workflow, { openPatient: false });
module.exports = { workflow };
