#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
'use strict';

const h = require('./lib/playwright-harness');
const {runWorkflow} = require('./lib/workflow-session');
const {createRecoverablePatientFixture, newOwnedMarker} = require('./lib/owned-patient');
const {viewerDocuments} = require('./document-viewer-review-actions-playwright-checks');
const {openMasterRecord} = require('./master-record-tabs-playwright-checks');
const {openChart, waitForNavbars} = require('./echart-navbar-modules-playwright-checks');
const {openInbox, setMode, openSidebar, search} = require('./inbox-file-forward-playwright-checks');

async function workflow(s) {
  const {sql, context, provider, marker, patient, recorder} = s;
  const destinationMarker = newOwnedMarker();
  const destinationFixture = createRecoverablePatientFixture({sql, marker: destinationMarker, provider});
  s.cleanup(() => destinationFixture.cleanup({browserClosed: true}));
  const destination = destinationFixture.create();
  const {docs, openViewer} = viewerDocuments(s, ['move', 'control']);
  const doc = docs.move;
  s.cleanup(() => {
    destinationFixture.verifyOwner();
    h.assert(sql.value('SELECT COUNT(*) FROM document WHERE document_no=? AND docdesc=? AND docfilename=?',
      [doc.id, doc.label, doc.filename]) === '1', 'The document fixture changed ownership');
    // The shared PDF remover only accepts the fixture's original chart. Remove exactly our second chart's links first.
    sql.execute("DELETE FROM ctl_document WHERE document_no=? AND module='demographic' AND module_id=?", [doc.id, destination]);
    sql.execute("DELETE FROM patientLabRouting WHERE lab_type='DOC' AND lab_no=? AND demographic_no=?", [doc.id, destination]);
  });

  function linkedNote(author, text) {
    const id = sql.value(`INSERT INTO casemgmt_note(update_date,observation_date,demographic_no,provider_no,note,signed,
      signing_provider_no,encounter_type,program_no,reporter_caisi_role,history,uuid,locked,archived)
      VALUES (NOW(),NOW(),?,?,?,1,?,'','0','1','',UUID(),'0',0); SELECT LAST_INSERT_ID()`,
    [patient, author, text, author]);
    h.assert(/^[1-9]\d*$/.test(id), 'The owned chart note was not created');
    sql.execute('INSERT INTO casemgmt_note_link(table_name,table_id,note_id) VALUES(5,?,?)', [doc.id, id]);
    return id;
  }
  const receipt = linkedNote('-1', `Document ${doc.label} created at noon by Provider.`);
  const narrative = linkedNote(provider, `${marker} independent clinical observation`);
  const correction = `Filing correction: document #${doc.id} was removed from this chart.`;
  const receiptOnDestination = `Document #${doc.id} was filed on this chart.`;
  const documentInChart = (chart, id) => chart.locator(`#leftNavBar a.links[onclick*="segmentID=${id}'"], #rightNavBar a.links[onclick*="segmentID=${id}'"]`).first();
  async function schedule() {
    const page = await context.newPage();
    await page.goto(s.scheduleUrl);
    return page;
  }

  await s.step('move through the filed viewer, repeat the accepted submission, and verify attributable history', async () => {
    const viewer = await openViewer(doc);
    await viewer.locator(`#changeFiledPatient${doc.id} summary`).click();
    await viewer.locator(`#autocompletedemo${doc.id}`).fill(destinationMarker);
    await viewer.locator(`#autocomplete_choices${doc.id} .ac-item`).filter({hasText: destinationMarker}).click();
    h.assert(await viewer.locator(`#demofind${doc.id}`).inputValue() === destination, 'The selected chart differs from the destination');
    const [reply] = await Promise.all([
      viewer.waitForResponse(r => r.request().method() === 'POST' && new URLSearchParams(r.request().postData()).get('method') === 'documentUpdateAjax'),
      viewer.locator(`#save${doc.id}`).click(),
    ]);
    h.assert(reply.ok() && String((await reply.json()).patientId) === destination, 'The document move was refused');
    await viewer.locator('input[name="filedPatient"][value="' + destination + '"]').waitFor({state: 'attached'});
    const replay = await context.request.post(reply.url(), {data: reply.request().postData(), headers: {
      'Content-Type': 'application/x-www-form-urlencoded', 'X-Requested-With': 'XMLHttpRequest',
      'CSRF-TOKEN': await reply.request().headerValue('CSRF-TOKEN'),
    }});
    h.assert(replay.ok() && String((await replay.json()).patientId) === destination, 'The accepted move could not be retried');
    await viewer.close();
    h.assert(JSON.stringify(sql.rows("SELECT module_id FROM ctl_document WHERE module='demographic' AND document_no=?", [doc.id])) === JSON.stringify([[destination]]),
      'The filed document has an unexpected chart owner');
    h.assert(JSON.stringify(sql.rows("SELECT demographic_no FROM patientLabRouting WHERE lab_type='DOC' AND lab_no=?", [doc.id])) === JSON.stringify([[destination]]),
      'Active inbox routing disagrees with the new owner');
    h.assert(sql.value('SELECT archived FROM casemgmt_note WHERE note_id=?', [receipt]) === '1', 'The former generated receipt remains current');
    h.assert(sql.value('SELECT COUNT(*) FROM casemgmt_note WHERE note_id=? AND archived=0 AND note=?', [narrative, marker + ' independent clinical observation']) === '1',
      'Independent clinical history was modified');
    for (const [owner, text] of [[patient, correction], [destination, receiptOnDestination]]) {
      h.assert(sql.value('SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=? AND note=? AND signed=1 AND signing_provider_no=? AND provider_no=? AND archived=0',
        [owner, text, provider, provider]) === '1', 'The chart correction is missing, duplicated or unattributable');
    }
    h.assert(JSON.stringify(sql.rows('SELECT n.demographic_no FROM casemgmt_note_link l JOIN casemgmt_note n ON n.note_id=l.note_id WHERE l.table_name=5 AND l.table_id=?', [doc.id]))
      === JSON.stringify([[destination]]), 'A note on the former chart still presents this document');
  });

  await s.step('reopen both charts and both patient-filtered inboxes', async () => {
    for (const [owner, surname, moved] of [[patient, marker, false], [destination, destinationMarker, true]]) {
      const {masterPage} = await openMasterRecord(context, await schedule(), recorder, {searchTerm: surname, preferredDemographicNo: owner, timeout: 20000});
      const chart = await openChart(context, masterPage, recorder, 20000);
      await waitForNavbars(chart, 20000);
      await documentInChart(chart, moved ? doc.id : docs.control.id).waitFor({state: 'attached'});
      h.assert(await documentInChart(chart, moved ? docs.control.id : doc.id).count() === 0, 'The reopened chart lists the other chart\'s document');
      await chart.close();
      const inbox = await openInbox(await schedule(), context, recorder, 'chart-move-inbox');
      await setMode(inbox, 'list');
      await openSidebar(inbox);
      await inbox.locator('#statusNew').check();
      await inbox.locator('#specificPatients').check();
      await inbox.locator('#inputLastName').fill(surname);
      await search(inbox);
      await inbox.locator(`#labdoc_DOC_${moved ? doc.id : docs.control.id}`).waitFor({state: 'visible'});
      h.assert(await inbox.locator(`#labdoc_DOC_${moved ? docs.control.id : doc.id}`).count() === 0, 'The reopened inbox retains the wrong chart assignment');
      await inbox.close();
    }
  });
}

if (require.main === module) runWorkflow('document-chart-move', workflow, {patientFixtureFactory: createRecoverablePatientFixture});
module.exports = {workflow};
