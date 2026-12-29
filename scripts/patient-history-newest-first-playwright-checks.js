#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * patient-history-newest-first — issues #6946 (MED1-D09-04, the lab list) and #6945 (MED1-D08-07,
 * Appt. History): the patient's lab list and appointment history listed oldest first.
 *
 * WHY THIS CHECK EXISTS. Both lists are built newest first by the server, as OSCAR 19 showed them:
 * the latest lab and the next or last visit at the top. The table script then sorted each list by
 * its first column, oldest first, so a clinician opening a long-standing patient's labs saw labs
 * from years ago and had to page to the end for this week's result. The lab list now keeps the
 * server's order (and a date header click sorts by the date itself), and the appointment history
 * sorts newest first by date and start time. A lab with no date also no longer fails the list.
 *
 * User paths:
 *   Inbox ▸ Create Lab (three labs for the patient) ▸ E-Chart ▸ Labs ▸ the patient's lab list
 *   (lab/ViewDemographicLab, popup).
 *   Schedule ▸ Search ▸ Master Record ▸ Appt. History (demographic/DemographicApptHistory).
 *
 * Asserted, on the harness's owned FAKE patient:
 *   1. The lab list lists the three labs newest first, though they were filed out of date order, and
 *      its date header sorts them by date, oldest first and then newest first.
 *   2. With one lab's date cleared (stored and in its message), the list still opens and lists it
 *      with an empty date.
 *   3. Appt. History lists its four appointments newest first, two on the same day by start time,
 *      latest first.
 *
 * Fixtures: four appointments seeded by SQL (name carries the run marker) and three labs filed
 * through Create Lab under accessions of this run. Cleanup deletes the appointments and the labs
 * (lab-forwarding-rules' removeOwnedHl7Labs) and asserts they are gone.
 *
 * Expected: PASS. Without the fix steps 1 and 3 fail (each list shows the oldest first) and step 2
 * fails (the lab list answers HTTP 500).
 */
const crypto = require('node:crypto');
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { runWorkflow } = require('./lib/workflow-session');
const { submitCreateLab } = require('./lab-manual-entry-cumulative-playwright-checks');
const { removeOwnedHl7Labs } = require('./lab-forwarding-rules-playwright-checks');

const TIMEOUT = 30000;
const q = h.sqlString;
const TEST = { code: '2010', name: 'HEMOGLOBIN', value: '140', unit: 'g/L', low: '120', high: '160', flag: 'N' };

async function workflow(s) {
  const { sql, patient, provider, marker } = s;
  const name = `${marker},Workflow`;
  s.cleanup(() => {
    sql.execute(`DELETE FROM appointment WHERE demographic_no=${patient} AND name=${q(name)}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM appointment WHERE demographic_no=${patient}`) === '0', 'Owned appointments were not removed');
  });
  // Seeded out of date order, so an insertion-order list cannot pass for a newest-first one.
  const seeded = [['-40 DAY', '09:00'], ['+20 DAY', '11:00'], ['-10 DAY', '09:00'], ['-10 DAY', '14:00']].map(([offset, start]) => {
    const id = sql.value(`INSERT INTO appointment
      (provider_no, appointment_date, start_time, end_time, name, demographic_no, program_id, notes, reason,
       location, resources, type, style, billing, status, createdatetime, updatedatetime, creator, remarks, urgency)
      VALUES (${q(provider)}, CURDATE() + INTERVAL ${offset}, ${q(`${start}:00`)}, ${q(`${start.slice(0, 2)}:14:00`)}, ${q(name)}, ${patient}, 0,
       '', ${q(`${marker} visit`)}, '', '', '', '', '', 't', NOW(), NOW(), ${q(provider)}, '', '');
      SELECT LAST_INSERT_ID()`);
    h.assert(/^[1-9]\d*$/.test(id || ''), 'An appointment fixture was not created');
    return id;
  });
  const newestFirst = sql.rows(`SELECT appointment_no FROM appointment WHERE demographic_no=${patient} AND name=${q(name)}
    ORDER BY appointment_date DESC, start_time DESC`).map(([id]) => id);
  h.assert(newestFirst.length === seeded.length, 'The appointment fixtures were not all created');

  const stamp = crypto.randomBytes(4).toString('hex').toUpperCase();
  // Filed out of date order: the middle date first, then the newest, then the oldest. As shown (M/d/yy
  // in an English locale) the dates do not sort as text: 10/2/24 comes before 3/5/22 and 9/14/23.
  const labs = ['2023-09-14', '2024-10-02', '2022-03-05'].map((date, index) => ({ date, accession: `NF${stamp}${index}` }));
  for (const lab of labs) {
    h.assert(sql.value(`SELECT COUNT(*) FROM hl7TextInfo WHERE accessionNum=${q(lab.accession)}`) === '0', 'A run accession is already in use');
  }
  s.cleanup(() => {
    const ids = labs.flatMap(lab => sql.rows(`SELECT lab_no FROM hl7TextInfo WHERE accessionNum=${q(lab.accession)}`).flat());
    removeOwnedHl7Labs(sql, ids);
    h.assert(labs.every(lab => sql.value(`SELECT COUNT(*) FROM hl7TextInfo WHERE accessionNum=${q(lab.accession)}`) === '0'),
      'The owned labs were not removed');
  });

  await s.step('the patient\'s lab list lists the labs newest first', async () => {
    for (const lab of labs) {
      const { form, inbox } = await submitCreateLab(s, { accession: lab.accession, tests: [TEST], date: lab.date, label: 'newest-first-lab' });
      lab.id = sql.value(`SELECT lab_no FROM hl7TextInfo WHERE accessionNum=${q(lab.accession)}`);
      h.assert(/^[1-9]\d*$/.test(lab.id || ''), `The ${lab.date} lab was not filed`);
      h.assert(sql.value(`SELECT demographic_no FROM patientLabRouting WHERE lab_type='HL7' AND lab_no=${lab.id}`) === patient,
        `The ${lab.date} lab was not matched to the patient`);
      await form.close();
      if (inbox !== s.schedule) await inbox.close();
    }
    const expected = [...labs].sort((a, b) => b.date.localeCompare(a.date)).map(lab => lab.id);
    const chart = await s.chart();
    const list = await s.popup(chart, chart.locator('a[onclick*="/lab/ViewDemographicLab?"]').first(), 'lab-list');
    await ui.dataTableRows(list, '#labResultsTbl', { timeout: TIMEOUT });
    // Each row's lab is the segmentID its link opens.
    const shown = await list.locator('#labResultsTbl tbody tr').evaluateAll(rows => rows.map(row => {
      const link = row.querySelector('a[href*="segmentID="], a[onclick*="segmentID="]');
      const target = link ? (link.getAttribute('href') + ' ' + (link.getAttribute('onclick') || '')) : '';
      return (/segmentID=(\d+)/.exec(target) || [])[1] || null;
    }).filter(Boolean));
    h.assert(JSON.stringify(shown) === JSON.stringify(expected),
      `The lab list shows the labs in the order ${JSON.stringify(shown)}, not newest first ${JSON.stringify(expected)}`);
    // The shown date is in the server's display format, which does not sort as text; a date header
    // click sorts by the date itself, oldest first, then newest first.
    const header = list.locator('#labResultsTbl thead th').first();
    for (const order of [[...expected].reverse(), expected]) {
      await header.click();
      const sorted = await list.locator('#labResultsTbl tbody tr').evaluateAll(rows => rows.map(row => {
        const link = row.querySelector('a[href*="segmentID="], a[onclick*="segmentID="]');
        const target = link ? (link.getAttribute('href') + ' ' + (link.getAttribute('onclick') || '')) : '';
        return (/segmentID=(\d+)/.exec(target) || [])[1] || null;
      }).filter(Boolean));
      h.assert(JSON.stringify(sorted) === JSON.stringify(order),
        `Sorting by the date header lists the labs as ${JSON.stringify(sorted)}, not by date ${JSON.stringify(order)}`);
    }
    await list.close();
  });

  await s.step('a lab with no date is listed instead of failing the list', async () => {
    // An imported or hand-filed lab can have no date the list can read: none in its message's order and
    // none stored. The oldest lab's stored date is cleared and its message's dates removed.
    const undated = labs.find(lab => lab.date === '2022-03-05');
    sql.execute(`UPDATE hl7TextInfo SET obr_date=NULL WHERE lab_no=${undated.id};
      UPDATE hl7TextMessage SET message=TO_BASE64(REPLACE(REPLACE(FROM_BASE64(message), '20220305', ''), '2022-03-05', ''))
      WHERE lab_id=${undated.id}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM hl7TextInfo WHERE lab_no=${undated.id} AND obr_date IS NULL`) === '1', 'The lab\'s date was not cleared');
    const chart = await s.chart();
    const [response] = await Promise.all([
      s.context.waitForEvent('response', { predicate: r => new URL(r.url()).pathname.endsWith('/lab/ViewDemographicLab'), timeout: TIMEOUT }),
      (async () => { undated.list = await s.popup(chart, chart.locator('a[onclick*="/lab/ViewDemographicLab?"]').first(), 'lab-list-undated'); })(),
    ]);
    const list = undated.list;
    h.assert(response.status() === 200, `The lab list answered HTTP ${response.status()} for a patient with an undated lab`);
    await h.assertNotErrorPage(list, 'lab list with an undated lab');
    await ui.dataTableRows(list, '#labResultsTbl', { timeout: TIMEOUT });
    const row = list.locator(`#labResultsTbl tbody tr:has(a[href*="segmentID=${undated.id}&"], a[onclick*="segmentID=${undated.id}&"])`);
    h.assert(await row.count() === 1, 'The undated lab is not listed');
    h.assert((await row.locator('td').first().innerText()).trim() === '', 'The undated lab shows a date');
    h.assert(await list.locator('#labResultsTbl tbody tr').count() === labs.length, 'The list does not show all the patient\'s labs');
    await list.close();
  });

  // Last: the Appt. History link navigates the Master Record page, which s.chart() opens the chart from.
  await s.step('Appt. History lists the appointments newest first', async () => {
    const outcome = await ui.clickOpensPopupOrNavigates(s.master, s.master.locator('#appt_hx a'),
      { context: s.context, recorder: s.recorder, label: 'appt-history', timeout: TIMEOUT });
    const history = outcome.page;
    await history.waitForURL(/\/demographic\/DemographicApptHistory/, { timeout: TIMEOUT });
    await ui.dataTableRows(history, '#apptHistoryTbl', { timeout: TIMEOUT });
    const shown = await history.locator('#apptHistoryTbl tbody tr[appt_no]').evaluateAll(rows => rows.map(row => row.getAttribute('appt_no')));
    h.assert(JSON.stringify(shown) === JSON.stringify(newestFirst),
      `Appt. History lists the appointments in the order ${JSON.stringify(shown)}, not newest first ${JSON.stringify(newestFirst)}`);
    if (outcome.isPopup) await history.close();
  });
}

if (require.main === module) runWorkflow('patient-history-newest-first', workflow);
module.exports = { workflow };
