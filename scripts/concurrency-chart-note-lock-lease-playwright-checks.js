#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
/*
 * Concurrency check: a note lock nobody is behind any more stops blocking the next provider
 * (issue #3423).
 *
 * User path: Schedule > Search > Master Record > E-Chart > a saved note's Edit link. Provider A
 * (the shared test login) opens a saved note for editing and holds its lock. Provider B (a
 * throwaway login of this run) clicks the same note's Edit link.
 *
 * Asserted:
 *   - while A's editor is open, B is told "being edited by another user" (control, as OSCAR 19);
 *   - once A's window has stopped reporting for longer than the lease (a closed laptop: its timers
 *     are stopped and the lock's time is moved back by SQL), B's click opens the note with no
 *     prompt and the same lock row now belongs to B;
 *   - when A's window comes back, its report that it is still open takes nothing back and raises
 *     no error (HTTP 200, marked lock-lost, nothing shown); its next draft save is refused with the
 *     autosave conflict message, as a displaced window's always was, and the lock stays B's;
 *   - B's open editor renews its lease (HTTP 204, the lock's time moves forward);
 *   - a lock row with no time at all, as an import or an older version left it, does not block:
 *     B opens that note with no prompt and the row becomes B's.
 * The lock's time is moved back by 25 hours, past the longest lease that can be configured, so the
 * check does not depend on casemgmt.note_lock_timeout_minutes.
 *
 * Fixtures: the owned FAKE- patient, two saved notes seeded by SQL for the test provider, one lock
 * row seeded by SQL, a throwaway login (lib/throwaway-login-fixture.js) given the test provider's
 * program memberships and default program; all removed by cleanup and asserted gone. Wave-7 sweep
 * "concurrency".
 */
const h = require('./lib/playwright-harness');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { throwawayLoginFixture } = require('./lib/throwaway-login-fixture');
const { openSecondSession, failureMark, consumeExpectedFailure } = require('./lib/concurrency-support');
const { openChart, waitForNavbars } = require('./echart-navbar-modules-playwright-checks');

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
  const seedNote = label => {
    const id = sql.value(`INSERT INTO casemgmt_note (update_date,observation_date,demographic_no,provider_no,note,signed,signing_provider_no,
      encounter_type,program_no,reporter_caisi_role,history,uuid,locked,archived) VALUES (NOW(),NOW(),${patient},${q(provider)},${q(`${marker} ${label}`)},1,${q(provider)},
      '',${q(program)},${q(role)},'x',UUID(),'0',0); SELECT LAST_INSERT_ID()`);
    h.assert(/^[1-9]\d*$/.test(id), 'The note fixture was not created');
    return id;
  };
  const noteId = seedNote('saved note under edit');
  const undatedNoteId = seedNote('saved note with an undated lock');
  const lockOf = note => sql.rows(`SELECT id, provider_no, IFNULL(lock_acquired,'') FROM casemgmt_note_lock
    WHERE demographic_no=${patient} AND note_id=${note} ORDER BY id`);
  const heldBy = (note, who) => `SELECT COUNT(*) FROM casemgmt_note_lock WHERE demographic_no=${patient} AND note_id=${note} AND provider_no=${q(who)}`;
  const BEING_EDITED = /being edited by another user/i;

  const aChart = await s.chart();
  let lockId;
  await s.step('provider A opens the note for editing and takes its lock', async () => {
    await aChart.locator(`#edit${noteId}`).click();
    await aChart.locator(`#caseNote_note${noteId}`).waitFor({ state: 'visible', timeout: 20000 });
    await expectValue(sql, heldBy(noteId, provider), '1', 'Provider A\'s edit did not take the note lock');
    const [row] = lockOf(noteId);
    h.assert(row[2] !== '', 'Provider A\'s lock carries no time, so it could never be told from an abandoned one');
    lockId = row[0];
  });
  let bChart;
  await s.step('while provider A\'s editor is open, provider B is told the note is being edited by another user', async () => {
    const b = await openSecondSession(s, { label: 'second-provider', config: { ...s.config, testUser: fixture.username } });
    bChart = await openChart(b.context, b.master, s.recorder, 20000);
    await waitForNavbars(bChart, 20000);
    const edit = bChart.locator(`#edit${noteId}`);
    await edit.waitFor({ state: 'visible', timeout: 20000 });
    const dialogs = await h.withExpectedDialogs(bChart, async () => {
      await edit.click();
      await bChart.waitForTimeout(1500); // the lock probe is a synchronous ajax call; the alert follows it
    });
    h.assert(dialogs.length === 1 && dialogs[0].type === 'alert' && BEING_EDITED.test(dialogs[0].text),
      `Provider B was not told the note is being edited by another user (${dialogs.length} dialog(s))`);
    h.assert(await bChart.locator(`#caseNote_note${noteId}`).count() === 0, 'Provider B got an editor on the note provider A is editing');
    h.assert(sql.value(heldBy(noteId, provider)) === '1', 'Provider A lost a lock it was still renewing');
  });
  await s.step('once provider A\'s window has stopped reporting for longer than the lease, provider B opens the note without a prompt', async () => {
    // A closed laptop: the window's timers stop, so nothing renews the lock, and time passes.
    // A build without the editor's report has no such timer; the check must then fail on what the
    // provider sees, not here.
    await aChart.evaluate(() => {
      clearAutoSaveTimer();
      if (typeof noteLockRenewalTimer !== 'undefined') clearInterval(noteLockRenewalTimer);
    });
    sql.execute(`UPDATE casemgmt_note_lock SET lock_acquired = lock_acquired - INTERVAL 25 HOUR WHERE id=${lockId}`);
    const [aged] = lockOf(noteId);
    const dialogs = await h.withExpectedDialogs(bChart, async () => {
      await bChart.locator(`#edit${noteId}`).click();
      // Either the editor opens or, on a build that still believes the lock, a dialog says why not.
      await Promise.race([
        bChart.locator(`#caseNote_note${noteId}`).waitFor({ state: 'visible', timeout: 20000 }),
        bChart.waitForEvent('dialog', { timeout: 20000 }).then(() => bChart.waitForTimeout(500), () => new Promise(() => {})),
      ]);
    });
    h.assert(dialogs.length === 0, `Provider B was prompted ${dialogs.length} time(s) on a note nobody was editing any more`
      + (dialogs.length ? `: ${dialogs[0].text.replace(/\s+/g, ' ')}` : ''));
    await bChart.locator(`#caseNote_note${noteId}`).waitFor({ state: 'visible', timeout: 20000 });
    await expectValue(sql, heldBy(noteId, fixture.providerNo), '1', 'The abandoned lock was not handed to provider B');
    const rows = lockOf(noteId);
    h.assert(rows.length === 1 && rows[0][0] === lockId, 'The note has a second lock row instead of the one row changing hands');
    h.assert(sql.value(`SELECT lock_acquired > ${q(aged[2])} FROM casemgmt_note_lock WHERE id=${lockId}`) === '1',
      'Provider B\'s lease does not start from the moment it took the note');
  });
  await s.step('provider A\'s window comes back: its report takes nothing back and raises no error', async () => {
    const mark = failureMark(s.recorder);
    const shown = () => aChart.evaluate(() => {
      const el = document.getElementById('autosaveTime');
      return el ? `${el.getAttribute('data-autosave-state')}|${el.textContent}` : null;
    });
    const before = await shown();
    const [report] = await Promise.all([
      aChart.waitForResponse(isEntry('renewNoteLock'), { timeout: 20000 }),
      // The timers resume, and the report that fell due while the window slept goes out.
      aChart.evaluate(() => { noteLockRenewedAt = 0; renewNoteLock(); }),
    ]);
    h.assert(report.status() === 200, `The returning window's report answered HTTP ${report.status()}, expected 200`);
    h.assert(report.headers()['x-carlos-note-lock-lost'] === 'true', 'The answer does not say the lock is no longer this window\'s');
    await report.finished();
    h.assert(await aChart.evaluate(() => lostNoteLock) === false && await shown() === before,
      'The report changed what the returning window shows');
    h.assert(s.recorder.badResponses.length === mark.responses && s.recorder.consoleIssues.length === mark.console,
      'The returning window\'s report was recorded as a failed request');
    h.assert(sql.value(heldBy(noteId, fixture.providerNo)) === '1' && lockOf(noteId).length === 1,
      'The returning window\'s report took the note back from provider B');
  });
  await s.step('provider A types on: the draft save is refused with the conflict message, and the lock stays provider B\'s', async () => {
    const conflict = await aChart.evaluate(() => draftSaveConflictMessage);
    h.assert(typeof conflict === 'string' && conflict.length > 0, 'The chart has no configured autosave conflict message');
    const typed = `${marker} typed in the window that came back`;
    await aChart.locator(`#caseNote_note${noteId}`).fill(typed);
    const mark = failureMark(s.recorder);
    const [refused] = await Promise.all([
      aChart.waitForResponse(isEntry('autosave'), { timeout: 20000 }),
      aChart.evaluate(() => autoSave()),
    ]);
    h.assert(refused.status() === 409, `The returning window's draft save answered HTTP ${refused.status()}, expected 409`);
    h.assert(refused.headers()['x-carlos-note-lock-lost'] === 'true', 'The refusal is not marked as a lost lock');
    await aChart.waitForFunction(() => lostNoteLock === true, null, { timeout: 10000 });
    const status = await aChart.evaluate(() => {
      const el = document.getElementById('autosaveTime');
      return el ? { state: el.getAttribute('data-autosave-state'), text: el.textContent } : null;
    });
    h.assert(status && status.state === 'conflict' && status.text === conflict,
      'The returning window does not show the autosave conflict message');
    consumeExpectedFailure(s.recorder, mark, { status: 409, path: /\/CaseManagementEntry$/ });
    h.assert(await aChart.locator(`#caseNote_note${noteId}`).inputValue() === typed, 'The returning window lost the text typed in it');
    h.assert(sql.value(`SELECT COUNT(*) FROM casemgmt_tmpsave WHERE demographic_no=${patient} AND note=${q(typed)}`) === '0',
      'The refused draft save was stored');
    h.assert(sql.value(heldBy(noteId, fixture.providerNo)) === '1' && lockOf(noteId).length === 1,
      'The returning window took the note back from provider B');
  });
  await s.step('provider B\'s open editor renews its lease', async () => {
    sql.execute(`UPDATE casemgmt_note_lock SET lock_acquired = lock_acquired - INTERVAL 2 MINUTE WHERE id=${lockId}`);
    const [aged] = lockOf(noteId);
    // Bring the next report forward and let the editor's own timer send it.
    const [report] = await Promise.all([
      bChart.waitForResponse(isEntry('renewNoteLock'), { timeout: 40000 }),
      bChart.evaluate(() => { noteLockRenewedAt = 0; }),
    ]);
    h.assert(report.status() === 204, `The editor's report answered HTTP ${report.status()}, expected 204`);
    h.assert(new URL(report.url()).searchParams.get('autoRefresh') === 'true',
      'The editor\'s report is not marked as a background request, so it would postpone the inactivity sign-out');
    await expectValue(sql, `SELECT lock_acquired > ${q(aged[2])} FROM casemgmt_note_lock WHERE id=${lockId} AND provider_no=${q(fixture.providerNo)}`,
      '1', 'The editor\'s report did not move the lease forward');
    h.assert(await bChart.evaluate(() => lostNoteLock) === false, 'Provider B\'s editor believes it lost its note');
  });
  await s.step('a lock row with no time, as an import or an older version left it, does not block provider B', async () => {
    const undatedLock = sql.value(`INSERT INTO casemgmt_note_lock (session_id, ip_address, provider_no, note_id, demographic_no, lock_acquired)
      VALUES ('session-that-ended-long-ago','192.0.2.1',${q(provider)},${undatedNoteId},${patient},NULL); SELECT LAST_INSERT_ID()`);
    h.assert(/^[1-9]\d*$/.test(undatedLock), 'The undated lock fixture was not created');
    const dialogs = await h.withExpectedDialogs(bChart, async () => {
      await bChart.locator(`#edit${undatedNoteId}`).click();
      await bChart.locator(`#caseNote_note${undatedNoteId}`).waitFor({ state: 'visible', timeout: 20000 });
    });
    h.assert(dialogs.length === 0, `Provider B was prompted ${dialogs.length} time(s) by a lock row that has no editor behind it`);
    await expectValue(sql, heldBy(undatedNoteId, fixture.providerNo), '1', 'The undated lock was not handed to provider B');
    const rows = lockOf(undatedNoteId);
    h.assert(rows.length === 1 && rows[0][0] === undatedLock && rows[0][2] !== '',
      'The undated lock row was duplicated or still carries no time');
  });
}

module.exports = { workflow };
if (require.main === module) runWorkflow('concurrency-chart-note-lock-lease', workflow, { openPatient: true });
