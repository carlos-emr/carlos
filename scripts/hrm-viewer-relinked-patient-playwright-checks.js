#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Hospital report viewer: after a report is unlinked from one patient and linked to another, its
 * Master, Appt Hist, Msg, Tickler and E-Chart buttons open the patient it is linked to now
 * (issue #7000).
 *
 * User path: Schedule > Inbox > list mode, filtered to the owned patient > the report's link (the
 * report viewer) > (remove) beside the patient > patient search > the second patient > each of the
 * five patient buttons.
 *
 * The viewer writes the linked patient's number into the five button handlers when the page is
 * rendered. Unlinking and linking again happen in place and only update a hidden field, so before
 * the fix every button went on opening the chart, messages and ticklers of the patient the report
 * had been taken away from: the wrong patient's record, opened from a report that named another.
 *
 * Asserted: before the change Master opens the first patient; after (remove) the five buttons are
 * disabled and the link is gone; after the second patient is chosen the link names them, and each
 * button asks the server for the second patient's page and never the first patient's.
 *
 * Fixtures: the owned FAKE- patient and a second owned FAKE- patient (lib/owned-patient.js), both
 * admitted to one of the test provider's programs so the patient search offers them; one owned
 * text HRM XML file in DOCUMENT_DIR with its HRMDocument, HRMDocumentToDemographic and
 * HRMDocumentToProvider rows. Cleanup removes those rows, the file, the admissions and the second
 * patient with everything the opened chart wrote for them, and asserts them gone. Requires
 * DOCUMENT_DIR; SKIPs without it, or when the test provider belongs to no program.
 */
const h = require('./lib/playwright-harness');
const { clickOpensPopup } = require('./lib/playwright-ui');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { createOwnedHrmReport } = require('./lib/gap-records-hrm-fixture');
const { createOwnedPatient, newOwnedMarker, removeOwnedPatient } = require('./lib/owned-patient');
const { openInbox, openSidebar, setMode, search } = require('./inbox-file-forward-playwright-checks');

const NAME = 'hrm-viewer-relinked-patient';
const TIMEOUT = 30000;
const q = h.sqlString;

/** The five patient buttons: element id prefix, the route each opens, and the parameter that names the patient. */
const BUTTONS = [
  ['mainMaster_', '/demographic/DemographicEdit', 'demographic_no', 'Master'],
  ['mainApptHistory_', '/demographic/DemographicApptHistory', 'demographic_no', 'Appt Hist'],
  ['msgBtn_', '/messenger/SendDemoMessage', 'demographic_no', 'Msg'],
  ['mainTickler_', '/tickler/ForwardDemographicTickler', 'demographic_no', 'Tickler'],
  ['mainEchart_', '/encounter/IncomingEncounter', 'demographicNo', 'E-Chart'],
];

async function workflow(s) {
  const { sql, marker, patient, provider, context, recorder } = s;
  const program = sql.value(`SELECT program_id FROM program_provider WHERE provider_no=${q(provider)} ORDER BY program_id LIMIT 1`);
  if (!/^[1-9]\d*$/.test(program)) throw new h.SkipCheck('The test provider belongs to no program, so the patient search cannot offer a patient');

  const otherMarker = newOwnedMarker();
  let other;
  s.cleanup(() => {
    if (!other) return;
    sql.execute(`DELETE FROM admission WHERE client_id=${other}`);
    removeOwnedPatient(sql, other, otherMarker);
    h.assert(sql.value(`SELECT COUNT(*) FROM demographic WHERE demographic_no=${other}`) === '0', 'The second owned patient was not removed');
  });
  other = createOwnedPatient(sql, { marker: otherMarker, provider, firstName: 'FAKE-Relinked' });
  // The Inbox name search and the report list need the empty HIN the demographic form stores.
  sql.execute(`UPDATE demographic SET hin='' WHERE demographic_no IN (${patient},${other})`);
  s.cleanup(() => sql.execute(`DELETE FROM admission WHERE client_id=${patient}`));
  for (const client of [patient, other]) {
    sql.execute(`INSERT INTO admission (client_id,program_id,provider_no,admission_date,admission_from_transfer,discharge_from_transfer,admission_status,lastUpdateDate)
      VALUES (${client},${program},${q(provider)},NOW(),0,0,'current',NOW())`);
  }

  const report = createOwnedHrmReport({ sql, marker, suffix: 'relink', description: `${marker} relink`,
    reportText: `${marker} HRM report to link to another patient` });
  s.cleanup(() => report.remove());
  const reportId = report.create();
  const key = q(reportId);
  sql.execute(`INSERT INTO HRMDocumentToDemographic (demographicNo,hrmDocumentId,timeAssigned) VALUES (${patient},${key},NOW());
    INSERT INTO HRMDocumentToProvider (providerNo,hrmDocumentId,signedOff,viewed) VALUES (${q(provider)},${key},0,0)`);

  let viewer;

  /**
   * Press one patient button and return the patient the page it opens was asked for. The request
   * is read, not the address the popup ends on: the chart and the tickler form move on from it.
   */
  async function patientOpenedBy([prefix, route, parameter, label]) {
    const asked = context.waitForEvent('request', { timeout: TIMEOUT,
      predicate: request => request.isNavigationRequest() && h.pathOnly(request.url()).endsWith(route) });
    asked.catch(() => {});
    const popup = await clickOpensPopup(viewer, viewer.locator(`[id="${prefix}${reportId}"]`),
      { context, recorder, label: `${NAME}-${label.replace(/\W+/g, '-').toLowerCase()}`, timeout: TIMEOUT });
    try {
      const request = await asked;
      await popup.waitForLoadState('load', { timeout: TIMEOUT });
      await h.assertNotErrorPage(popup, `the ${label} window`);
      return new URL(request.url()).searchParams.get(parameter);
    } finally {
      await popup.close().catch(() => {});
    }
  }

  await s.step('the report opens from the Inbox linked to the first patient, and Master opens that patient', async () => {
    const inbox = await openInbox(s.schedule, context, recorder, `${NAME}-inbox`);
    await setMode(inbox, 'list');
    await openSidebar(inbox);
    await inbox.locator('#statusNew').check();
    await inbox.locator('#specificPatients').check();
    await inbox.locator('#inputLastName').fill(marker);
    await search(inbox);
    const row = inbox.locator(`tr[data-lab-type="HRM"][data-segment-id="${reportId}"]`);
    await row.first().waitFor({ state: 'visible', timeout: TIMEOUT });
    viewer = await clickOpensPopup(inbox, row.locator('a[data-on-click="inboxhub.open-report"], a[onclick*="reportWindow"]').first(),
      { context, recorder, label: `${NAME}-viewer`, timeout: TIMEOUT });
    await viewer.locator(`#hrmdoc_${reportId}`).waitFor({ state: 'attached', timeout: TIMEOUT });
    h.assert(await viewer.locator(`[id="demofind${reportId}hrm"]`).inputValue() === patient,
      'The viewer does not hold the first patient as the linked patient');
    h.assert(await patientOpenedBy(BUTTONS[0]) === patient, 'Master did not open the patient the report is linked to');
  });

  await s.step('(remove) unlinks the report and disables the five patient buttons', async () => {
    await viewer.locator(`#demostatus${reportId} a`, { hasText: '(remove)' }).click();
    await expectValue(sql, `SELECT COUNT(*) FROM HRMDocumentToDemographic WHERE hrmDocumentId=${key}`, '0', '(remove) did not delete the patient link');
    for (const [prefix, , , label] of BUTTONS) {
      await viewer.locator(`[id="${prefix}${reportId}"]:disabled`).waitFor({ state: 'attached', timeout: TIMEOUT })
        .catch(() => h.assert(false, `${label} stays enabled while the report is linked to no patient`));
    }
  });

  await s.step('linking the second patient makes every patient button open that patient, never the first', async () => {
    const input = viewer.locator(`#autocompletedemo${reportId}hrm`);
    await input.waitFor({ state: 'visible', timeout: TIMEOUT });
    await input.click();
    await input.pressSequentially(otherMarker, { delay: 40 });
    const choice = viewer.locator('ul.ui-autocomplete:visible li').filter({ hasText: otherMarker }).first();
    await choice.waitFor({ timeout: TIMEOUT });
    await choice.click();
    await expectValue(sql, `SELECT IFNULL(GROUP_CONCAT(demographicNo),'') FROM HRMDocumentToDemographic WHERE hrmDocumentId=${key}`,
      other, 'Picking the second patient did not link the report to them');
    await viewer.locator(`#demostatus${reportId} a`, { hasText: '(remove)' }).waitFor({ timeout: TIMEOUT });
    h.assert(await viewer.locator(`[id="demofind${reportId}hrm"]`).inputValue() === other,
      'The viewer does not hold the second patient as the linked patient');
    for (const button of BUTTONS) {
      const label = button[3];
      await viewer.locator(`[id="${button[0]}${reportId}"]:enabled`).waitFor({ state: 'attached', timeout: TIMEOUT })
        .catch(() => h.assert(false, `${label} stays disabled after the report was linked to a patient`));
      const opened = await patientOpenedBy(button);
      h.assert(opened !== patient, `${label} opened the patient the report was unlinked from`);
      h.assert(opened === other, `${label} did not open the patient the report is linked to now`);
    }
  });
}

module.exports = { workflow };
if (require.main === module) runWorkflow(NAME, workflow, { openPatient: true });
