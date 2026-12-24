#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Concurrency check: a provider opens a chart while another provider is editing the note the chart
 * would have opened for them (issue #6992).
 *
 * User path: Schedule > Search > Master Record > E-Chart. A chart opens on the provider's last
 * unsigned note. Provider B (a throwaway login of this run) has one; provider A (the shared test
 * login) opens it with its Edit link and holds its lock. Provider B then opens the chart.
 *
 * Asserted, as OSCAR 19 shows it: B is told once "Another user is currently editing this note" and
 * gets a new note instead. And underneath: B holds its own lock on that new note, so B can type and
 * save it (HTTP 200, one new stored note, the note A is editing unchanged); A keeps its lock; B's
 * editor then reports that it is still open and is answered 204, never "lock lost". Before the fix
 * B's new note had no lock and every save and draft save of it was refused.
 *
 * Fixtures: the owned FAKE- patient, one unsigned note seeded by SQL for the throwaway provider, a
 * throwaway login (lib/throwaway-login-fixture.js) given the test provider's program memberships and
 * default program; all removed by cleanup and asserted gone. Wave-7 sweep "concurrency".
 */
const h = require('./lib/playwright-harness');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { throwawayLoginFixture } = require('./lib/throwaway-login-fixture');
const { openSecondSession } = require('./lib/concurrency-support');
const { openChart, waitForNavbars } = require('./echart-navbar-modules-playwright-checks');

const LOCKED = 'Another user is currently editing this note.  Please try again later.';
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
    if (notes.length) {
      sql.execute(`DELETE FROM casemgmt_note_link WHERE note_id IN (${notes.join(',')});
        DELETE FROM casemgmt_issue_notes WHERE note_id IN (${notes.join(',')});
        DELETE FROM casemgmt_note_ext WHERE note_id IN (${notes.join(',')});
        DELETE FROM casemgmt_note WHERE demographic_no=${patient} AND note_id IN (${notes.join(',')})`);
    }
    sql.execute(`DELETE FROM eChart WHERE demographicNo=${patient};
      DELETE FROM casemgmt_note_lock WHERE demographic_no=${patient};
      DELETE FROM casemgmt_tmpsave WHERE demographic_no=${patient}`);
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM casemgmt_note_lock WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM casemgmt_tmpsave WHERE demographic_no=${patient})`) === '0',
    'Owned notes, note locks or drafts were not removed');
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
  const unsignedText = `${marker} provider B's unsigned note`;
  const newText = `${marker} provider B's new note beside the locked one`;
  // Provider B's last unsigned note: the note B's chart opens on.
  const noteId = sql.value(`INSERT INTO casemgmt_note (update_date,observation_date,demographic_no,provider_no,note,signed,signing_provider_no,
    encounter_type,program_no,reporter_caisi_role,history,uuid,locked,archived) VALUES (NOW(),NOW(),${patient},${q(fixture.providerNo)},${q(unsignedText)},0,'',
    '',${q(program)},${q(role)},${q(unsignedText)},UUID(),'0',0); SELECT LAST_INSERT_ID()`);
  h.assert(/^[1-9]\d*$/.test(noteId), 'The note fixture was not created');
  const locksOn = (note, who) => `SELECT COUNT(*) FROM casemgmt_note_lock WHERE demographic_no=${patient} AND note_id=${note} AND provider_no=${q(who)}`;
  const storedNote = () => JSON.stringify(sql.rows(`SELECT note_id, uuid, note, signed, provider_no FROM casemgmt_note
    WHERE uuid=(SELECT uuid FROM casemgmt_note WHERE note_id=${noteId}) ORDER BY note_id`));
  const editorOf = chart => chart.locator('#encMainDiv textarea[name="caseNote_note"]');

  const aChart = await s.chart();
  await s.step('provider A opens provider B\'s unsigned note for editing and takes its lock', async () => {
    const dialogs = await h.withExpectedDialogs(aChart, async () => {
      await aChart.locator(`#edit${noteId}`).click();
      await aChart.locator(`#caseNote_note${noteId}`).waitFor({ state: 'visible', timeout: 20000 });
    });
    h.assert(dialogs.length <= 1 && dialogs.every(dialog => dialog.type === 'confirm' && /has not been signed by the owner/.test(dialog.text)),
      `Opening another provider's unsigned note raised something other than the unsigned-note confirmation (${dialogs.length} dialog(s))`);
    await expectValue(sql, locksOn(noteId, provider), '1', 'Provider A\'s edit did not take the note lock');
  });
  const before = storedNote();
  const alerts = [];
  let bChart;
  await s.step('provider B opens the chart: told once that another user is editing the note, and given a new note', async () => {
    const b = await openSecondSession(s, {
      label: 'second-provider',
      config: { ...s.config, testUser: fixture.username },
      async dialogHandler(dialog, entry) {
        if (dialog.type() === 'alert' && dialog.message() === LOCKED) { alerts.push(entry); await dialog.accept(); return; }
        s.recorder.unexpectedDialogs.push(entry);
        await dialog.dismiss();
      },
    });
    bChart = await openChart(b.context, b.master, s.recorder, 20000);
    await waitForNavbars(bChart, 20000);
    await editorOf(bChart).waitFor({ state: 'visible', timeout: 20000 });
    h.assert(alerts.length === 1, `Provider B was told ${alerts.length} time(s) that another user is editing the note, expected once`);
    h.assert(await bChart.locator(`#caseNote_note${noteId}`).count() === 0, 'Provider B got an editor on the note provider A is editing');
    const opened = await bChart.evaluate(() => Number(document.forms.caseManagementEntryForm.noteId.value));
    h.assert(opened <= 0, `Provider B's chart opened note ${opened}, expected a new note`);
  });
  await s.step('provider B holds its own lock on the new note; provider A keeps the lock on the note it is editing', async () => {
    await expectValue(sql, locksOn(0, fixture.providerNo), '1', 'Provider B\'s new note has no lock of its own');
    h.assert(sql.value(locksOn(noteId, fixture.providerNo)) === '0', 'Provider B holds a lock on the note provider A is editing');
    h.assert(sql.value(locksOn(noteId, provider)) === '1', 'Provider A lost the note lock when provider B opened the chart');
    h.assert(sql.value(`SELECT COUNT(*) FROM casemgmt_note_lock WHERE demographic_no=${patient}`) === '2',
      'Opening the chart left a lock row that belongs to neither editor');
    h.assert(await aChart.locator(`#caseNote_note${noteId}`).isVisible(), 'Provider A\'s editor was closed when provider B opened the chart');
  });
  await s.step('provider B types in the new note and saves it', async () => {
    const editor = editorOf(bChart);
    await editor.click();
    await editor.fill(newText);
    const [saved] = await Promise.all([bChart.waitForResponse(isEntry('save'), { timeout: 30000 }), bChart.locator('#saveImg').first().click()]);
    h.assert(saved.status() === 200, `Provider B's save of its new note answered HTTP ${saved.status()}`);
    await expectValue(sql, `SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient} AND note=${q(newText)} AND provider_no=${q(fixture.providerNo)}`,
      '1', 'Provider B\'s new note did not reach casemgmt_note');
    h.assert(sql.value(`SELECT COUNT(DISTINCT uuid) FROM casemgmt_note WHERE demographic_no=${patient}`) === '2',
      'Provider B\'s text was not stored as a note of its own');
    h.assert(storedNote() === before, 'The note provider A is editing was changed by provider B\'s save');
    h.assert(sql.value(locksOn(noteId, provider)) === '1', 'Provider A lost the note lock to provider B\'s save');
  });
  await s.step('provider B\'s open editor reports that it still holds its note and is not told the lock was lost', async () => {
    // Bring the next report forward and let the editor's own timer send it.
    const [report] = await Promise.all([
      bChart.waitForResponse(isEntry('renewNoteLock'), { timeout: 40000 }),
      bChart.evaluate(() => { noteLockRenewedAt = 0; }),
    ]);
    h.assert(report.status() === 204, `The editor's report answered HTTP ${report.status()}, expected 204`);
    h.assert(new URL(report.url()).searchParams.get('autoRefresh') === 'true',
      'The editor\'s report is not marked as a background request, so it would postpone the inactivity sign-out');
    h.assert(await bChart.evaluate(() => lostNoteLock) === false, 'Provider B\'s editor believes it lost its note');
  });
}

module.exports = { workflow };
if (require.main === module) runWorkflow('concurrency-chart-note-locked-on-open', workflow, { openPatient: true });
