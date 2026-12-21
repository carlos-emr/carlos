#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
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
const { csrfToken } = require('./lib/front-door-checks');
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
  await s.step('the saved REST report preserves confirmed doses and withholds unclassified eligibility', async () => {
    // The REST report selects by age. Use an unoccupied birth year to restrict it to the three owned charts.
    const birthYear = Array.from({length: 30}, (_, offset) => 1900 - offset)
      .find(year => sql.value('SELECT COUNT(*) FROM demographic WHERE year_of_birth=?', [String(year)]) === '0');
    h.assert(birthYear, 'Could not isolate the synthetic REST report cohort');
    sql.execute('UPDATE demographic SET year_of_birth=? WHERE demographic_no IN (?, ?, ?) AND last_name LIKE ?',
      [String(birthYear), ids.before, ids.on, ids.after, `${marker}-P%`]);
    const reportName = `${marker} REST`;
    s.cleanup(() => {
      sql.execute('DELETE FROM PreventionReport WHERE reportName=? AND providerNo=?', [reportName, provider]);
      h.assert(sql.value('SELECT COUNT(*) FROM PreventionReport WHERE reportName=?', [reportName]) === '0',
        'The owned REST report definition survived cleanup');
    });
    const asOf = Date.parse(`${AS_OF}T12:00:00Z`);
    const criteria = {reportName, ageStyle:'3', ageCalc:'1', age1:String(Number(AS_OF.slice(0, 4)) - birthYear),
      ageAsOf:asOf, rosterAsOf:asOf, preventions:[{name:'Inf', dateCalcType:1, asOfDate:asOf,
        cutoffTimefromAsOfDate:12, howManyPreventions:1}]};
    sql.execute('INSERT INTO PreventionReport (providerNo,reportName,json,uuid,createDate,updateDate,active,archived) VALUES (?,?,?,UUID(),NOW(),NOW(),0,1)',
      [provider, reportName, JSON.stringify(criteria)]);
    const id = sql.value('SELECT id FROM PreventionReport WHERE providerNo=? AND reportName=?', [provider, reportName]);
    h.assert(/^[1-9]\d*$/.test(id), 'The owned REST report definition was not created');
    const response = await s.context.request.post(h.appUrl(s.config.baseUrl, `/ws/rs/reporting/preventionReport/runReport/${id}`), {
      data:{providerNo:provider}, maxRedirects:0,
      headers:{'X-Requested-With':'XMLHttpRequest', 'CSRF-TOKEN':await csrfToken(report, s.config.baseUrl)},
    });
    try {
      h.assert(response.status() === 200, `The REST prevention report returned HTTP ${response.status()}`);
      const result = await response.json();
      h.assert(result.totalPatients === 3 && result.up2date === 1 && result.eligibilityReviewPatients === 2
        && !Object.hasOwn(result, 'ineligiblePatients'), 'The REST report published an unconfirmed cohort total');
      const byId = new Map(result.items.map(item => [String(item.demographicNo), item]));
      const mixed = byId.get(ids.before), onlyIneligible = byId.get(ids.after), confirmed = byId.get(ids.on);
      h.assert(mixed?.state === 'Eligibility requires review' && mixed.lastDate && mixed.bonusStatus === 'N',
        'The mixed REST history lost its administered dose or received a billing bonus');
      h.assert(onlyIneligible?.state === 'Eligibility requires review' && !onlyIneligible.lastDate && onlyIneligible.bonusStatus === 'N',
        'The REST report represented an ineligible event as a dose');
      h.assert(confirmed?.state === 'Up to date' && confirmed.lastDate, 'The REST report lost the unaffected administered dose');
    } finally {
      await response.dispose();
    }
  });
}

if (require.main === module) runWorkflow('boundary-date-prevention-report', workflow, { openPatient: false });
module.exports = { workflow };
