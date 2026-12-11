#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
'use strict';

const h = require('./lib/playwright-harness');
const {runWorkflow} = require('./lib/workflow-session');
const {createRecoverablePatientFixture, newOwnedMarker, removeOwnedPatient} = require('./lib/owned-patient');
const {failureMark, consumeExpectedFailure} = require('./lib/concurrency-support');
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
  const program = sql.value(`SELECT pp.program_id FROM program_provider pp JOIN program p ON p.id=pp.program_id
    WHERE pp.provider_no=? ORDER BY (p.name='OSCAR') DESC,pp.program_id LIMIT 1`, [provider]);
  h.assert(/^[1-9]\d*$/.test(program), 'The viewer provider needs a program for the in-domain patient search');
  function admitForSearch(owner, surname) {
    const identity = [owner, program, provider, surname];
    const owned = 'client_id=? AND program_id=? AND provider_no=? AND admission_notes=?';
    const remove = () => {
      sql.execute('DELETE FROM admission WHERE ' + owned, identity);
      h.assert(sql.value('SELECT COUNT(*) FROM admission WHERE ' + owned, identity) === '0', 'The test admission survived cleanup');
    };
    s.cleanup(remove);
    sql.execute(`INSERT INTO admission(client_id,program_id,provider_no,admission_notes,admission_date,
      admission_from_transfer,discharge_from_transfer,admission_status,lastUpdateDate)
      VALUES (?,?,?,?,NOW(),0,0,'current',NOW())`, identity);
    return remove;
  }
  admitForSearch(destination, destinationMarker);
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

  function linkedNote(author, text, history) {
    const id = sql.insertId(`INSERT INTO casemgmt_note(update_date,observation_date,demographic_no,provider_no,note,signed,
      signing_provider_no,encounter_type,program_no,reporter_caisi_role,history,uuid,locked,archived)
      VALUES (NOW(),NOW(),?,?,?,1,?,'','0','1',?,UUID(),'0',0)`,
    [patient, author, text, author, history]);
    h.assert(/^[1-9]\d*$/.test(id), 'The owned chart note was not created');
    sql.execute('INSERT INTO casemgmt_note_link(table_name,table_id,note_id) VALUES(5,?,?)', [doc.id, id]);
    return id;
  }
  const receiptText = `Document ${doc.label} created at noon by Provider.`;
  const receipt = linkedNote('-1', receiptText, receiptText);
  const narrative = linkedNote(provider, `${marker} independent clinical observation`, '');
  const correction = `Filing correction: document #${doc.id} was removed from this chart.`;
  const receiptOnDestination = `Document #${doc.id} was filed on this chart.`;
  const documentInChart = (chart, id) => chart.locator(`#leftNavBar a.links[onclick*="segmentID=${id}'"], #rightNavBar a.links[onclick*="segmentID=${id}'"]`).first();
  async function schedule() {
    const page = await context.newPage();
    await page.goto(s.scheduleUrl);
    return page;
  }

  async function selectPatient(viewer, surname, id) {
    await viewer.locator(`#changeFiledPatient${doc.id} summary`).click();
    const [response] = await Promise.all([
      viewer.waitForResponse(r => r.request().method() === 'POST' && new URL(r.url()).pathname.endsWith('/demographic/SearchDemographic')
        && new URLSearchParams(r.request().postData()).get('term') === surname).catch(error => {
          throw new Error('The document viewer did not query the selected patient search term', {cause: error});
        }),
      viewer.locator(`#autocompletedemo${doc.id}`).fill(surname),
    ]);
    const suggestions = await response.json();
    h.assert(response.ok() && Array.isArray(suggestions) && suggestions.some(item => String(item.value) === id),
      'The patient search did not offer the owned in-domain chart');
    await viewer.locator(`#autocomplete_choices${doc.id} .ac-item`).filter({hasText: surname}).click();
    h.assert(await viewer.locator(`#forms_${doc.id} input[name="demog"]`).inputValue() === id, 'The selected chart differs from the destination');
    h.assert(await viewer.locator(`#save${doc.id}`).isEnabled(), 'Selecting the destination did not enable the document save');
    h.assert(await viewer.locator(`#demofind${doc.id}`).inputValue() === patient && await viewer.locator(`#mainMaster_${doc.id}`).isEnabled(),
      'The chart actions left the filed chart before the assignment was confirmed');
  }
  async function submit(viewer) {
    const [reply] = await Promise.all([
      viewer.waitForResponse(r => r.request().method() === 'POST' && new URLSearchParams(r.request().postData()).get('method') === 'documentUpdateAjax').catch(error => {
        throw new Error('The document metadata submission did not receive a response', {cause: error});
      }),
      viewer.locator(`#save${doc.id}`).click(),
    ]);
    return reply;
  }
  await s.step('a destination removed after selection leaves all clinical rows on the former chart', async () => {
    const withdrawnMarker = newOwnedMarker();
    const withdrawnFixture = createRecoverablePatientFixture({sql, marker: withdrawnMarker, provider});
    let removed = false;
    s.cleanup(() => { if (!removed) withdrawnFixture.cleanup({browserClosed: true}); });
    const withdrawn = withdrawnFixture.create();
    const endAdmission = admitForSearch(withdrawn, withdrawnMarker);
    const viewer = await openViewer(doc);
    await selectPatient(viewer, withdrawnMarker, withdrawn);
    endAdmission();
    removeOwnedPatient(sql, withdrawn, withdrawnMarker);
    removed = true;
    const state = () => JSON.stringify([
      sql.rows('SELECT * FROM document WHERE document_no=?', [doc.id]),
      sql.rows('SELECT * FROM ctl_document WHERE document_no=? ORDER BY module,module_id', [doc.id]),
      sql.rows("SELECT * FROM patientLabRouting WHERE lab_type='DOC' AND lab_no=? ORDER BY id", [doc.id]),
      sql.rows('SELECT * FROM casemgmt_note WHERE demographic_no IN (?,?) ORDER BY note_id', [patient, withdrawn]),
      sql.rows('SELECT * FROM casemgmt_note_link WHERE table_name=5 AND table_id=? ORDER BY id', [doc.id]),
    ]);
    const before = state();
    const mark = failureMark(recorder);
    const reply = await submit(viewer);
    h.assert(reply.status() === 400 && (await reply.json()).accepted === false, 'The missing destination was not refused');
    await viewer.waitForFunction(id => document.getElementById('document-metadata-status-' + id)?.textContent
      === window.CarlosDocumentMutationMessages.rejected, doc.id);
    consumeExpectedFailure(recorder, mark, {status: 400, path: /\/documentManager\/ManageDocument$/});
    h.assert(state() === before, 'The refused move changed the stored document, ownership, route, notes or links');
    await viewer.close();
  });
  await s.step('move through the filed viewer, repeat the accepted submission, and verify attributable history', async () => {
    const viewer = await openViewer(doc);
    const changePatient = viewer.locator(`#changeFiledPatient${doc.id} summary`);
    await changePatient.click();
    await viewer.locator(`#autocompletedemo${doc.id}`).fill('a');
    h.assert(await viewer.locator(`#save${doc.id}`).isDisabled(), 'A partial patient search enabled submission');
    await changePatient.click();
    await viewer.waitForFunction(id => !document.getElementById('save' + id).disabled, doc.id);
    h.assert(await viewer.locator(`#forms_${doc.id} input[name="demog"]`).inputValue() === patient
      && await viewer.locator(`#mainMaster_${doc.id}`).isEnabled(), 'Abandoning the search did not restore the filed patient and controls');
    await selectPatient(viewer, destinationMarker, destination);
    const reply = await submit(viewer);
    h.assert(reply.ok(), 'The document move was refused');
    // The viewer reloads as soon as it validates the JSON acknowledgment. Its new form identifies the committed chart.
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
