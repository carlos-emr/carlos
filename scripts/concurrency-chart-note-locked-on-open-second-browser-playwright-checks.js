#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Concurrency check: the new note a chart opens beside a note another provider is editing
 * (issue #6992), for the two things that new note must get right now that it can be saved.
 *
 * User path: Schedule > Search > Master Record > E-Chart. Provider B (a throwaway login of this
 * run) has an unsigned note with an issue assigned; provider A (the shared test login) opens it
 * with its Edit link and holds its lock. Provider B opens the chart in one browser, then in a
 * second one.
 *
 * Asserted:
 *   - B's first browser is told once "Another user is currently editing this note" and gets a new
 *     note. That note shows none of the locked note's issues ticked.
 *   - B's second browser is told the same once, and is then asked the OSCAR 19 question "You have
 *     started to edit this note in another window ... Do you wish to continue?", because B's
 *     new-note lock is live in the first browser. Continuing moves that lock to the second one.
 *     Without the question the lock stayed with the first browser and every save in the second
 *     was refused.
 *   - the first browser, now displaced, has its draft save refused (HTTP 409, the conflict
 *     message) and keeps its text; the second types and saves (HTTP 200).
 *   - the saved note is a note of its own with no issue assigned; the note A is editing, its
 *     issue and A's lock are unchanged.
 *
 * Fixtures: the owned FAKE- patient, one patient issue and one unsigned note carrying it, seeded by
 * SQL for the throwaway provider, a throwaway login (lib/throwaway-login-fixture.js) given the test
 * provider's program memberships and default program; all removed by cleanup and asserted gone.
 * Wave-7 sweep "concurrency".
 */
const h = require('./lib/playwright-harness');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { throwawayLoginFixture } = require('./lib/throwaway-login-fixture');
const { openSecondSession, failureMark, consumeExpectedFailure } = require('./lib/concurrency-support');
const { openChart, waitForNavbars } = require('./echart-navbar-modules-playwright-checks');

const LOCKED = 'Another user is currently editing this note.  Please try again later.';
const CONTINUE = /^You have started to edit this note in another window at .*\.\nDo you wish to continue\?$/;
const isEntry = method => response => response.request().method() === 'POST'
  && h.pathOnly(response.url()).endsWith('/CaseManagementEntry')
  && new URLSearchParams(response.request().postData() || '').get('method') === method;

async function workflow(s) {
  const { sql, patient, marker, provider } = s;
  const q = h.sqlString;
  const fixture = throwawayLoginFixture({ sql, marker, provider, testUser: s.config.testUser });
  s.cleanup(() => fixture.cleanup());
  fixture.create();
  s.cleanup(() => {
    const notes = sql.rows(`SELECT note_id FROM casemgmt_note WHERE demographic_no=${patient}`).map(row => row[0]);
    h.assert(notes.every(id => /^[1-9]\d*$/.test(id)), 'Owned note id is invalid');
    sql.execute(`DELETE FROM casemgmt_issue_notes WHERE id IN (SELECT id FROM casemgmt_issue WHERE demographic_no=${patient})`);
    if (notes.length) {
      sql.execute(`DELETE FROM casemgmt_note_link WHERE note_id IN (${notes.join(',')});
        DELETE FROM casemgmt_issue_notes WHERE note_id IN (${notes.join(',')});
        DELETE FROM casemgmt_note_ext WHERE note_id IN (${notes.join(',')});
        DELETE FROM casemgmt_note WHERE demographic_no=${patient} AND note_id IN (${notes.join(',')})`);
    }
    sql.execute(`DELETE FROM casemgmt_issue WHERE demographic_no=${patient};
      DELETE FROM eChart WHERE demographicNo=${patient};
      DELETE FROM casemgmt_note_lock WHERE demographic_no=${patient};
      DELETE FROM casemgmt_tmpsave WHERE demographic_no=${patient}`);
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM casemgmt_issue WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM casemgmt_note_lock WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM casemgmt_tmpsave WHERE demographic_no=${patient})`) === '0',
    'Owned notes, issues, note locks or drafts were not removed');
  });
  s.cleanup(() => {
    sql.execute(`DELETE FROM provider_default_program WHERE provider_no=${q(fixture.providerNo)}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM provider_default_program WHERE provider_no=${q(fixture.providerNo)}`) === '0', 'The throwaway default program was not removed');
  });
  // The throwaway holds the same program memberships as the test provider, so the same chart is open to it.
  sql.execute(`INSERT INTO program_provider (program_id,provider_no,role_id,team_id)
    SELECT program_id,${q(fixture.providerNo)},role_id,team_id FROM program_provider WHERE provider_no=${q(provider)}`);
  sql.execute(`INSERT INTO provider_default_program (provider_no,program_id,signnote)
    SELECT ${q(fixture.providerNo)},program_id,signnote FROM provider_default_program WHERE provider_no=${q(provider)}`);
  const program = sql.value(`SELECT id FROM program WHERE name='OSCAR' ORDER BY id LIMIT 1`);
  const role = sql.value(`SELECT role_id FROM program_provider WHERE provider_no=${q(provider)} AND program_id=${program || 0} LIMIT 1`);
  h.assert(program && role, 'The default OSCAR program or the test provider\'s role in it is missing');
  // An issue from the clinic's own list (not one of the chart's summary boxes), assigned to the patient.
  const catalogIssue = sql.value(`SELECT issue_id FROM issue WHERE type<>'system' ORDER BY issue_id LIMIT 1`);
  if (!catalogIssue) throw new h.SkipCheck('This database has no issue outside the chart summary boxes to assign to a note');
  const patientIssue = sql.value(`INSERT INTO casemgmt_issue (demographic_no,issue_id,acute,certain,major,resolved,program_id,type,update_date)
    SELECT ${patient},issue_id,0,0,0,0,${q(program)},role,NOW() FROM issue WHERE issue_id=${catalogIssue}; SELECT LAST_INSERT_ID()`);
  h.assert(/^[1-9]\d*$/.test(patientIssue), 'The patient issue fixture was not created');
  const unsignedText = `${marker} provider B's unsigned note with an issue`;
  const firstText = `${marker} typed in provider B's first browser`;
  const secondText = `${marker} provider B's new note, saved from the second browser`;
  // Provider B's last unsigned note: the note B's chart opens on. It carries the issue.
  const noteId = sql.value(`INSERT INTO casemgmt_note (update_date,observation_date,demographic_no,provider_no,note,signed,signing_provider_no,
    encounter_type,program_no,reporter_caisi_role,history,uuid,locked,archived) VALUES (NOW(),NOW(),${patient},${q(fixture.providerNo)},${q(unsignedText)},0,'',
    '',${q(program)},${q(role)},${q(unsignedText)},UUID(),'0',0); SELECT LAST_INSERT_ID()`);
  h.assert(/^[1-9]\d*$/.test(noteId), 'The note fixture was not created');
  sql.execute(`INSERT INTO casemgmt_issue_notes (id,note_id) VALUES (${patientIssue},${noteId})`);
  const locksOn = (note, who) => `SELECT COUNT(*) FROM casemgmt_note_lock WHERE demographic_no=${patient} AND note_id=${note} AND provider_no=${q(who)}`;
  const newNoteLock = () => sql.rows(`SELECT id, session_id FROM casemgmt_note_lock WHERE demographic_no=${patient} AND note_id=0 AND provider_no=${q(fixture.providerNo)}`);
  const storedNote = () => JSON.stringify(sql.rows(`SELECT note_id, uuid, note, signed, provider_no FROM casemgmt_note
    WHERE uuid=(SELECT uuid FROM casemgmt_note WHERE note_id=${noteId}) ORDER BY note_id`));
  const issuesOf = note => sql.rows(`SELECT id FROM casemgmt_issue_notes WHERE note_id=${note} ORDER BY id`).map(row => row[0]).join(',');
  const editorOf = chart => chart.locator('#encMainDiv textarea[name="caseNote_note"]');
  const issueBox = chart => chart.locator(`#noteIssues input[type="checkbox"][data-issue-id="${patientIssue}"]`);
  const tickedIssues = chart => chart.locator('#noteIssues input[type="checkbox"]:checked').count();

  const aChart = await s.chart();
  await s.step('provider A opens provider B\'s unsigned note for editing: its issue is ticked, and A holds its lock', async () => {
    const dialogs = await h.withExpectedDialogs(aChart, async () => {
      await aChart.locator(`#edit${noteId}`).click();
      await aChart.locator(`#caseNote_note${noteId}`).waitFor({ state: 'visible', timeout: 20000 });
    });
    h.assert(dialogs.length <= 1 && dialogs.every(dialog => dialog.type === 'confirm' && /has not been signed by the owner/.test(dialog.text)),
      `Opening another provider's unsigned note raised something other than the unsigned-note confirmation (${dialogs.length} dialog(s))`);
    await expectValue(sql, locksOn(noteId, provider), '1', 'Provider A\'s edit did not take the note lock');
    // The control for everything below: this chart lists the issue and ticks it for the note that carries it.
    await issueBox(aChart).waitFor({ state: 'attached', timeout: 20000 });
    h.assert(await issueBox(aChart).isChecked(), 'The editor of the note that carries the issue does not show it ticked');
  });
  const before = storedNote();
  const alerts = { first: [], second: [] };
  const questions = [];
  const session = label => openSecondSession(s, {
    label,
    config: { ...s.config, testUser: fixture.username },
    async dialogHandler(dialog, entry) {
      if (dialog.type() === 'alert' && dialog.message() === LOCKED) { alerts[label].push(entry); await dialog.accept(); return; }
      if (label === 'second' && dialog.type() === 'confirm' && CONTINUE.test(dialog.message())) { questions.push(entry); await dialog.accept(); return; }
      s.recorder.unexpectedDialogs.push(entry);
      await dialog.dismiss();
    },
  });
  let firstChart;
  await s.step('provider B\'s first browser opens the chart: told once, given a new note with none of the locked note\'s issues ticked', async () => {
    const first = await session('first');
    firstChart = await openChart(first.context, first.master, s.recorder, 20000);
    await waitForNavbars(firstChart, 20000);
    await editorOf(firstChart).waitFor({ state: 'visible', timeout: 20000 });
    h.assert(alerts.first.length === 1, `Provider B was told ${alerts.first.length} time(s) that another user is editing the note, expected once`);
    h.assert(await firstChart.locator(`#caseNote_note${noteId}`).count() === 0, 'Provider B got an editor on the note provider A is editing');
    const opened = await firstChart.evaluate(() => Number(document.forms.caseManagementEntryForm.noteId.value));
    h.assert(opened <= 0, `Provider B's chart opened note ${opened}, expected a new note`);
    await issueBox(firstChart).waitFor({ state: 'attached', timeout: 20000 });
    h.assert(await tickedIssues(firstChart) === 0,
      'The new note opened beside the locked note shows that note\'s issue ticked, and would be saved with it');
    await expectValue(sql, locksOn(0, fixture.providerNo), '1', 'Provider B\'s new note has no lock of its own');
  });
  const firstLock = newNoteLock();
  let secondChart;
  await s.step('provider B\'s second browser opens the chart: told once, then asked whether to continue here, and the new-note lock moves to it', async () => {
    const second = await session('second');
    const [moved, chart] = await Promise.all([
      second.context.waitForEvent('response', { predicate: isEntry('updateNoteLock'), timeout: 60000 }),
      openChart(second.context, second.master, s.recorder, 20000),
    ]);
    secondChart = chart;
    h.assert(moved.status() === 200, `Moving the new-note lock to the second browser answered HTTP ${moved.status()}`);
    await waitForNavbars(secondChart, 20000);
    await editorOf(secondChart).waitFor({ state: 'visible', timeout: 20000 });
    h.assert(alerts.second.length === 1, `The second browser was told ${alerts.second.length} time(s) that another user is editing the note, expected once`);
    h.assert(questions.length === 1,
      `The second browser was asked ${questions.length} time(s) whether to continue the note started in another window, expected once`);
    h.assert(await secondChart.locator(`#caseNote_note${noteId}`).count() === 0, 'The second browser got an editor on the note provider A is editing');
    h.assert(await tickedIssues(secondChart) === 0, 'The second browser\'s new note shows the locked note\'s issue ticked');
    const now = newNoteLock();
    h.assert(now.length === 1 && now[0][0] === firstLock[0][0], 'Provider B does not hold exactly the one new-note lock it held before');
    h.assert(now[0][1] !== firstLock[0][1], 'The new-note lock still belongs to the first browser');
    h.assert(sql.value(locksOn(noteId, provider)) === '1', 'Provider A lost the note lock when provider B opened the chart again');
  });
  await s.step('the first browser, displaced, has its draft save refused and keeps its text', async () => {
    const conflict = await firstChart.evaluate(() => draftSaveConflictMessage);
    h.assert(typeof conflict === 'string' && conflict.length > 0, 'The chart has no configured autosave conflict message');
    await editorOf(firstChart).fill(firstText);
    const mark = failureMark(s.recorder);
    const [refused] = await Promise.all([
      firstChart.waitForResponse(isEntry('autosave'), { timeout: 20000 }),
      firstChart.evaluate(() => autoSave()),
    ]);
    h.assert(refused.status() === 409, `The displaced browser's draft save answered HTTP ${refused.status()}, expected 409`);
    await firstChart.waitForFunction(() => lostNoteLock === true, null, { timeout: 10000 });
    const status = await firstChart.evaluate(() => {
      const el = document.getElementById('autosaveTime');
      return el ? { state: el.getAttribute('data-autosave-state'), text: el.textContent } : null;
    });
    h.assert(status && status.state === 'conflict' && status.text === conflict, 'The displaced browser does not show the autosave conflict message');
    consumeExpectedFailure(s.recorder, mark, { status: 409, path: /\/CaseManagementEntry$/ });
    h.assert(await editorOf(firstChart).inputValue() === firstText, 'The displaced browser lost the text typed in it');
    h.assert(sql.value(`SELECT COUNT(*) FROM casemgmt_tmpsave WHERE demographic_no=${patient} AND note=${q(firstText)}`) === '0',
      'The refused draft save was stored');
  });
  await s.step('the second browser types in the new note and saves it: a note of its own, with no issue assigned', async () => {
    const editor = editorOf(secondChart);
    await editor.click();
    await editor.fill(secondText);
    const [saved] = await Promise.all([secondChart.waitForResponse(isEntry('save'), { timeout: 30000 }), secondChart.locator('#saveImg').first().click()]);
    h.assert(saved.status() === 200, `The second browser's save of its new note answered HTTP ${saved.status()}`);
    await expectValue(sql, `SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient} AND note=${q(secondText)} AND provider_no=${q(fixture.providerNo)}`,
      '1', 'The new note did not reach casemgmt_note');
    const savedId = sql.value(`SELECT note_id FROM casemgmt_note WHERE demographic_no=${patient} AND note=${q(secondText)}`);
    h.assert(sql.value(`SELECT COUNT(DISTINCT uuid) FROM casemgmt_note WHERE demographic_no=${patient}`) === '2',
      'The text was not stored as a note of its own');
    h.assert(issuesOf(savedId) === '', 'The new note was saved with the issue of the note another provider is editing');
    h.assert(issuesOf(noteId) === patientIssue, 'The note provider A is editing lost its issue');
    h.assert(storedNote() === before, 'The note provider A is editing was changed by provider B\'s save');
    h.assert(sql.value(locksOn(noteId, provider)) === '1', 'Provider A lost the note lock to provider B\'s save');
    h.assert(sql.value(`SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient} AND note=${q(firstText)}`) === '0',
      'The displaced browser\'s text was stored');
  });
}

module.exports = { workflow };
if (require.main === module) runWorkflow('concurrency-chart-note-locked-on-open-second-browser', workflow, { openPatient: true });
